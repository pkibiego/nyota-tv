package com.nyota.tv.protection.publicdns

import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

interface RelayTun {
    fun read(buffer: ByteArray): Int
    fun write(packet: ByteArray, length: Int)
    fun close()
}

/**
 * Local DNS-only relay used by Public AdGuard DNS mode. It reads IPv4 DNS packets from the tun,
 * forwards the DNS payload to AdGuard's public resolvers through protected upstream sockets, and
 * writes the response packet back. Only DNS to the configured upstream addresses is processed.
 */
class PublicDnsRelay(
    private val tun: RelayTun,
    private val upstream: DnsUpstream,
    private val upstreams: List<InetAddress>,
    private val onRelayed: () -> Unit = {},
    private val timeoutMs: Int = 3_000,
    private val workers: ExecutorService = Executors.newFixedThreadPool(4) { runnable ->
        Thread(runnable, "nyota-dns-relay").apply { isDaemon = true }
    }
) {
    @Volatile
    private var running = false
    private val writeLock = Any()
    private val tcpConnections = ConcurrentHashMap<TcpKey, TcpConnection>()

    fun run() {
        running = true
        val buffer = ByteArray(4096)
        try {
            while (running) {
                val length = tun.read(buffer)
                if (length <= 0) break
                handlePacket(buffer, length)
            }
        } catch (_: Exception) {
            // Socket/tun closed during shutdown.
        } finally {
            running = false
            closeTcpConnections()
            workers.shutdownNow()
        }
    }

    fun stop() {
        running = false
        closeTcpConnections()
        runCatching { tun.close() }
    }

    fun isRunning(): Boolean = running

    private fun handlePacket(buffer: ByteArray, length: Int) {
        val udp = DnsPacket.parseUdpDns(buffer, length)
        if (udp != null) {
            if (!isAllowedDns(udp.dstIp, udp.dstPort)) return
            if (udp.payload.size < 12) return
            workers.execute {
                if (!running) return@execute
                val response = queryUdp(udp.payload)
                if (response != null && running) {
                    val reply = DnsPacket.buildUdpPacket(
                        srcIp = udp.dstIp,
                        srcPort = udp.dstPort,
                        dstIp = udp.srcIp,
                        dstPort = udp.srcPort,
                        payload = response
                    )
                    synchronized(writeLock) { tun.write(reply, reply.size) }
                    onRelayed()
                }
            }
            return
        }
        val tcp = DnsPacket.parseTcpDns(buffer, length) ?: return
        if (!isAllowedDns(tcp.dstIp, tcp.dstPort)) return
        handleTcp(tcp)
    }

    private fun isAllowedDns(dstIp: ByteArray, dstPort: Int): Boolean =
        dstPort == 53 && upstreams.any { it.address.contentEquals(dstIp) }

    private fun queryUdp(query: ByteArray): ByteArray? {
        for (server in upstreams) {
            val response = upstream.exchangeUdp(server, 53, query, timeoutMs) ?: continue
            if (response.size >= 12 &&
                response[0] == query[0] &&
                response[1] == query[1]
            ) {
                return response
            }
        }
        return null
    }

    private fun handleTcp(segment: TcpDnsSegment) {
        val key = TcpKey(
            clientIp = segment.srcIp.toList(),
            clientPort = segment.srcPort,
            serverIp = segment.dstIp.toList(),
            serverPort = segment.dstPort
        )
        val isSyn = segment.flags and DnsPacket.TCP_SYN != 0
        val isAck = segment.flags and DnsPacket.TCP_ACK != 0
        val isRst = segment.flags and DnsPacket.TCP_RST != 0
        val isFin = segment.flags and DnsPacket.TCP_FIN != 0

        val existing = tcpConnections[key]
        if (isSyn && !isAck) {
            if (existing != null) {
                sendTcp(existing, existing.serverSeq, existing.clientNextSeq, DnsPacket.TCP_SYN or DnsPacket.TCP_ACK, ByteArray(0))
                return
            }
            val server = upstreams.firstOrNull { it.address.contentEquals(segment.dstIp) } ?: return
            val stream = upstream.openTcp(server, segment.dstPort, timeoutMs) ?: return
            val serverSeq = (System.nanoTime() and 0x7FFFFFFFL).toInt()
            val connection = TcpConnection(
                key = key,
                clientIp = segment.srcIp,
                clientPort = segment.srcPort,
                serverIp = segment.dstIp,
                serverPort = segment.dstPort,
                clientNextSeq = segment.seq + 1,
                serverSeq = serverSeq,
                stream = stream
            )
            tcpConnections[key] = connection
            sendTcp(connection, serverSeq, connection.clientNextSeq, DnsPacket.TCP_SYN or DnsPacket.TCP_ACK, ByteArray(0))
            return
        }

        val connection = existing ?: return
        if (isRst) {
            closeConnection(connection)
            return
        }
        if (isFin) {
            sendTcp(
                connection,
                connection.serverSeq,
                connection.clientNextSeq,
                DnsPacket.TCP_FIN or DnsPacket.TCP_ACK,
                ByteArray(0)
            )
            closeConnection(connection)
            return
        }
        if (segment.payload.isNotEmpty()) {
            if (segment.seq != connection.clientNextSeq) {
                sendTcp(
                    connection,
                    connection.serverSeq,
                    connection.clientNextSeq,
                    DnsPacket.TCP_ACK,
                    ByteArray(0)
                )
                return
            }
            connection.clientNextSeq += segment.payload.size
            sendTcp(
                connection,
                connection.serverSeq,
                connection.clientNextSeq,
                DnsPacket.TCP_ACK,
                ByteArray(0)
            )
            runCatching {
                connection.stream.write(segment.payload)
                val response = readDnsTcpMessage(connection, timeoutMs)
                if (response != null) {
                    sendTcpPayload(connection, response)
                }
            }.onFailure { closeConnection(connection) }
        }
    }

    private fun readDnsTcpMessage(connection: TcpConnection, timeoutMs: Int): ByteArray? {
        val header = ByteArray(2)
        if (!readFully(connection, header, timeoutMs)) return null
        val length = ((header[0].toInt() and 0xFF) shl 8) or (header[1].toInt() and 0xFF)
        if (length <= 0 || length > 65535) return null
        val body = ByteArray(length)
        if (!readFully(connection, body, timeoutMs)) return null
        val message = ByteArray(2 + length)
        message[0] = header[0]
        message[1] = header[1]
        System.arraycopy(body, 0, message, 2, length)
        return message
    }

    private fun readFully(connection: TcpConnection, target: ByteArray, timeoutMs: Int): Boolean {
        var offset = 0
        while (offset < target.size) {
            val buffer = ByteArray(target.size - offset)
            val read = connection.stream.read(buffer, timeoutMs)
            if (read <= 0) return false
            System.arraycopy(buffer, 0, target, offset, read)
            offset += read
        }
        return true
    }

    private fun sendTcpPayload(connection: TcpConnection, first: ByteArray) {
        var remaining = first
        while (remaining.isNotEmpty()) {
            val chunkSize = minOf(remaining.size, MAX_TCP_PAYLOAD)
            val chunk = remaining.copyOfRange(0, chunkSize)
            sendTcp(
                connection,
                connection.serverSeq,
                connection.clientNextSeq,
                DnsPacket.TCP_PSH or DnsPacket.TCP_ACK,
                chunk
            )
            connection.serverSeq += chunk.size
            remaining = remaining.copyOfRange(chunkSize, remaining.size)
        }
        onRelayed()
    }

    private fun sendTcp(
        connection: TcpConnection,
        seq: Int,
        ack: Int,
        flags: Int,
        payload: ByteArray
    ) {
        val packet = DnsPacket.buildTcpPacket(
            srcIp = connection.serverIp,
            srcPort = connection.serverPort,
            dstIp = connection.clientIp,
            dstPort = connection.clientPort,
            seq = seq,
            ack = ack,
            flags = flags,
            payload = payload
        )
        synchronized(writeLock) { tun.write(packet, packet.size) }
    }

    private fun closeConnection(connection: TcpConnection) {
        tcpConnections.remove(connection.key)
        runCatching { connection.stream.close() }
    }

    private fun closeTcpConnections() {
        tcpConnections.values.forEach { connection ->
            runCatching { connection.stream.close() }
        }
        tcpConnections.clear()
    }

    private data class TcpKey(
        val clientIp: List<Byte>,
        val clientPort: Int,
        val serverIp: List<Byte>,
        val serverPort: Int
    )

    private class TcpConnection(
        val key: TcpKey,
        val clientIp: ByteArray,
        val clientPort: Int,
        val serverIp: ByteArray,
        val serverPort: Int,
        var clientNextSeq: Int,
        var serverSeq: Int,
        val stream: TcpStream
    )

    private companion object {
        const val MAX_TCP_PAYLOAD = 1400
    }
}
