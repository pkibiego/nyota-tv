package com.nyota.tv.protection.publicdns

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DnsPacketTest {

    private val clientIp = byteArrayOf(10, 111.toByte(), 222.toByte(), 1)
    private val serverIp = byteArrayOf(94.toByte(), 140.toByte(), 14, 14)
    private val query = byteArrayOf(
        0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
        'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
        3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
        0x00, 0x00, 0x01, 0x00, 0x01
    )

    @Test
    fun udpRoundTripPreservesFieldsAndChecksum() {
        val packet = DnsPacket.buildUdpPacket(
            srcIp = clientIp,
            srcPort = 5353,
            dstIp = serverIp,
            dstPort = 53,
            payload = query
        )
        assertEquals("IPv4 header checksum must verify to zero", 0, DnsPacket.ipChecksum(packet, 0, 20))
        val parsed = DnsPacket.parseUdpDns(packet, packet.size)
        assertNotNull(parsed)
        parsed!!
        assertArrayEquals(clientIp, parsed.srcIp)
        assertArrayEquals(serverIp, parsed.dstIp)
        assertEquals(5353, parsed.srcPort)
        assertEquals(53, parsed.dstPort)
        assertArrayEquals(query, parsed.payload)
    }

    @Test
    fun tcpRoundTripPreservesFieldsAndChecksum() {
        val packet = DnsPacket.buildTcpPacket(
            srcIp = serverIp,
            srcPort = 53,
            dstIp = clientIp,
            dstPort = 55555,
            seq = 123456,
            ack = 789,
            flags = DnsPacket.TCP_PSH or DnsPacket.TCP_ACK,
            payload = query
        )
        assertEquals("IPv4 header checksum must verify to zero", 0, DnsPacket.ipChecksum(packet, 0, 20))
        val parsed = DnsPacket.parseTcpDns(packet, packet.size)
        assertNotNull(parsed)
        parsed!!
        assertArrayEquals(serverIp, parsed.srcIp)
        assertArrayEquals(clientIp, parsed.dstIp)
        assertEquals(53, parsed.srcPort)
        assertEquals(55555, parsed.dstPort)
        assertEquals(123456, parsed.seq)
        assertEquals(789, parsed.ack)
        assertEquals(DnsPacket.TCP_PSH or DnsPacket.TCP_ACK, parsed.flags)
        assertArrayEquals(query, parsed.payload)
    }

    @Test
    fun invalidPacketsAreRejected() {
        val udp = DnsPacket.buildUdpPacket(clientIp, 5353, serverIp, 53, query)
        val ipv6 = udp.copyOf().also { it[0] = 0x60 }
        assertNull(DnsPacket.parseUdpDns(ipv6, ipv6.size))
        assertNull(DnsPacket.parseUdpDns(udp, 10))
        assertNull(DnsPacket.parseTcpDns(udp, udp.size))

        val tcp = DnsPacket.buildTcpPacket(
            clientIp, 55555, serverIp, 53, 1, 0, DnsPacket.TCP_SYN, ByteArray(0)
        )
        assertNull(DnsPacket.parseUdpDns(tcp, tcp.size))
        val truncated = tcp.copyOf().also {
            it[2] = 0
            it[3] = 20
        }
        assertNull(DnsPacket.parseTcpDns(truncated, truncated.size))
    }
}
