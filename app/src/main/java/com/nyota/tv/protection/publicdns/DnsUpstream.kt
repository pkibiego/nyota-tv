package com.nyota.tv.protection.publicdns

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

interface TcpStream {
    fun write(bytes: ByteArray)
    fun read(buffer: ByteArray, timeoutMs: Int): Int
    fun close()
}

interface DnsUpstream {
    fun exchangeUdp(
        server: InetAddress,
        port: Int,
        query: ByteArray,
        timeoutMs: Int
    ): ByteArray?

    fun openTcp(server: InetAddress, port: Int, timeoutMs: Int): TcpStream?
}

/**
 * Socket-based upstream used on-device. Every socket is handed to the VpnService protector so
 * upstream traffic bypasses the local tun and never loops back into the relay.
 */
class SocketDnsUpstream(private val protect: (Any) -> Boolean) : DnsUpstream {

    override fun exchangeUdp(
        server: InetAddress,
        port: Int,
        query: ByteArray,
        timeoutMs: Int
    ): ByteArray? = runCatching {
        DatagramSocket().use { socket ->
            protect(socket)
            socket.soTimeout = timeoutMs
            socket.send(DatagramPacket(query, query.size, server, port))
            val buffer = ByteArray(4096)
            val response = DatagramPacket(buffer, buffer.size)
            socket.receive(response)
            buffer.copyOf(response.length)
        }
    }.getOrNull()

    override fun openTcp(server: InetAddress, port: Int, timeoutMs: Int): TcpStream? {
        val socket = Socket()
        return try {
            protect(socket)
            socket.soTimeout = timeoutMs
            socket.connect(InetSocketAddress(server, port), timeoutMs)
            object : TcpStream {
                override fun write(bytes: ByteArray) {
                    socket.getOutputStream().write(bytes)
                    socket.getOutputStream().flush()
                }

                override fun read(buffer: ByteArray, timeoutMs: Int): Int {
                    socket.soTimeout = timeoutMs
                    return socket.getInputStream().read(buffer)
                }

                override fun close() {
                    runCatching { socket.close() }
                }
            }
        } catch (_: Exception) {
            runCatching { socket.close() }
            null
        }
    }
}
