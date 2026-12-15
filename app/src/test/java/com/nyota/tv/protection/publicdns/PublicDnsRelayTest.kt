package com.nyota.tv.protection.publicdns

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicDnsRelayTest {

    private val clientIp = byteArrayOf(10, 111.toByte(), 222.toByte(), 1)
    private val primary = InetAddress.getByAddress(byteArrayOf(94.toByte(), 140.toByte(), 14, 14))
    private val secondary = InetAddress.getByAddress(byteArrayOf(94.toByte(), 140.toByte(), 15, 15))
    private val query = byteArrayOf(
        0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
        'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
        3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
        0x00, 0x00, 0x01, 0x00, 0x01
    )
    private val response = query.copyOf().also { it[2] = 0x81.toByte() }

    @Test
    fun udpQueryIsForwardedToPrimaryAndWrittenBack() {
        val tun = FakeTun()
        val upstream = FakeUpstream(primaryResponse = response)
        val relayed = AtomicInteger(0)
        val relay = PublicDnsRelay(tun, upstream, listOf(primary, secondary), { relayed.incrementAndGet() })
        val thread = Thread { relay.run() }.apply { start() }

        tun.enqueue(
            DnsPacket.buildUdpPacket(clientIp, 5353, primary.address, 53, query)
        )
        val written = tun.awaitWrite(2000)
        assertNotNull("relay must write a response packet", written)
        val parsed = DnsPacket.parseUdpDns(written!!, written.size)
        assertNotNull(parsed)
        parsed!!
        assertArrayEquals(primary.address, parsed.srcIp)
        assertArrayEquals(clientIp, parsed.dstIp)
        assertEquals(53, parsed.srcPort)
        assertEquals(5353, parsed.dstPort)
        assertArrayEquals(response, parsed.payload)
        assertTrue(upstream.queries.get() == 1)
        assertEquals(1, relayed.get())

        relay.stop()
        thread.join(2000)
    }

    @Test
    fun udpFallsBackToSecondaryWhenPrimaryReturnsNothing() {
        val tun = FakeTun()
        val upstream = FakeUpstream(primaryResponse = null, secondaryResponse = response)
        val relay = PublicDnsRelay(tun, upstream, listOf(primary, secondary))
        val thread = Thread { relay.run() }.apply { start() }

        tun.enqueue(
            DnsPacket.buildUdpPacket(clientIp, 5353, primary.address, 53, query)
        )
        val written = tun.awaitWrite(2000)
        assertNotNull(written)
        val parsed = DnsPacket.parseUdpDns(written!!, written.size)!!
        assertArrayEquals(response, parsed.payload)
        assertEquals(2, upstream.queries.get())

        relay.stop()
        thread.join(2000)
    }

    @Test
    fun nonAdguardDestinationIsDropped() {
        val tun = FakeTun()
        val upstream = FakeUpstream(primaryResponse = response)
        val relay = PublicDnsRelay(tun, upstream, listOf(primary, secondary))
        val thread = Thread { relay.run() }.apply { start() }

        val otherDns = byteArrayOf(1, 1, 1, 1)
        tun.enqueue(DnsPacket.buildUdpPacket(clientIp, 5353, otherDns, 53, query))
        assertNull("packets to other resolvers must be dropped", tun.pollWrite(400))
        assertEquals(0, upstream.queries.get())

        relay.stop()
        thread.join(2000)
    }

    @Test
    fun tcpQueryIsProxiedAndAnswered() {
        val tun = FakeTun()
        val message = byteArrayOf(0x00, query.size.toByte()) + query
        val dnsResponse = byteArrayOf(0x00, response.size.toByte()) + response
        val tcpStream = FakeTcpStream(dnsResponse)
        val upstream = FakeUpstream(primaryResponse = response, tcpStream = tcpStream)
        val relay = PublicDnsRelay(tun, upstream, listOf(primary, secondary))
        val thread = Thread { relay.run() }.apply { start() }

        val clientSeq = 1000
        tun.enqueue(
            DnsPacket.buildTcpPacket(
                clientIp, 55555, primary.address, 53,
                seq = clientSeq, ack = 0, flags = DnsPacket.TCP_SYN, payload = ByteArray(0)
            )
        )
        tun.enqueue(
            DnsPacket.buildTcpPacket(
                clientIp, 55555, primary.address, 53,
                seq = clientSeq + 1, ack = 0,
                flags = DnsPacket.TCP_PSH or DnsPacket.TCP_ACK, payload = message
            )
        )

        val synAckBytes = tun.awaitWrite(2000)!!
        val synAck = DnsPacket.parseTcpDns(synAckBytes, synAckBytes.size)!!
        assertEquals(DnsPacket.TCP_SYN or DnsPacket.TCP_ACK, synAck.flags)
        assertEquals(clientSeq + 1, synAck.ack)
        assertTrue(synAck.payload.isEmpty())

        val ackBytes = tun.awaitWrite(2000)!!
        val ack = DnsPacket.parseTcpDns(ackBytes, ackBytes.size)!!
        assertEquals(DnsPacket.TCP_ACK, ack.flags)
        assertEquals(clientSeq + 1 + message.size, ack.ack)

        val responseBytes = tun.awaitWrite(2000)!!
        val responseSegment = DnsPacket.parseTcpDns(responseBytes, responseBytes.size)!!
        assertEquals(DnsPacket.TCP_PSH or DnsPacket.TCP_ACK, responseSegment.flags)
        assertArrayEquals(dnsResponse, responseSegment.payload)
        assertArrayEquals(message, tcpStream.written.toByteArray())

        relay.stop()
        thread.join(2000)
    }

    private class FakeTun : RelayTun {
        private val incoming = LinkedBlockingQueue<ByteArray>()
        private val outgoing = LinkedBlockingQueue<ByteArray>()

        fun enqueue(packet: ByteArray) {
            incoming.offer(packet)
        }

        override fun read(buffer: ByteArray): Int {
            val packet = incoming.take()
            if (packet.isEmpty()) return -1
            System.arraycopy(packet, 0, buffer, 0, packet.size)
            return packet.size
        }

        override fun write(packet: ByteArray, length: Int) {
            outgoing.offer(packet.copyOf(length))
        }

        fun awaitWrite(timeoutMs: Long): ByteArray? =
            outgoing.poll(timeoutMs, TimeUnit.MILLISECONDS)

        fun pollWrite(timeoutMs: Long): ByteArray? =
            outgoing.poll(timeoutMs, TimeUnit.MILLISECONDS)

        override fun close() {
            incoming.offer(ByteArray(0))
        }
    }

    private class FakeTcpStream(private val response: ByteArray) : TcpStream {
        val written = ByteArrayOutputStream()
        private var position = 0
        private val latch = CountDownLatch(1)

        override fun write(bytes: ByteArray) {
            written.write(bytes)
        }

        override fun read(buffer: ByteArray, timeoutMs: Int): Int {
            if (position >= response.size) return -1
            val count = minOf(buffer.size, response.size - position)
            System.arraycopy(response, position, buffer, 0, count)
            position += count
            return count
        }

        override fun close() {
            latch.countDown()
        }
    }

    private class FakeUpstream(
        private val primaryResponse: ByteArray?,
        private val secondaryResponse: ByteArray? = primaryResponse,
        private val tcpStream: FakeTcpStream? = null
    ) : DnsUpstream {
        val queries = AtomicInteger(0)

        override fun exchangeUdp(
            server: InetAddress,
            port: Int,
            query: ByteArray,
            timeoutMs: Int
        ): ByteArray? {
            queries.incrementAndGet()
            return if (server.address.contentEquals(byteArrayOf(94.toByte(), 140.toByte(), 14, 14))) {
                primaryResponse
            } else {
                secondaryResponse
            }
        }

        override fun openTcp(server: InetAddress, port: Int, timeoutMs: Int): TcpStream? =
            tcpStream
    }
}
