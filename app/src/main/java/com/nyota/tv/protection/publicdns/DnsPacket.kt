package com.nyota.tv.protection.publicdns

data class UdpDnsQuery(
    val srcIp: ByteArray,
    val srcPort: Int,
    val dstIp: ByteArray,
    val dstPort: Int,
    val payload: ByteArray,
    val ipId: Int,
    val ttl: Int
)

data class TcpDnsSegment(
    val srcIp: ByteArray,
    val srcPort: Int,
    val dstIp: ByteArray,
    val dstPort: Int,
    val seq: Int,
    val ack: Int,
    val flags: Int,
    val payload: ByteArray,
    val window: Int,
    val ipId: Int,
    val ttl: Int
)

object DnsPacket {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17
    const val TCP_SYN = 0x02
    const val TCP_ACK = 0x10
    const val TCP_PSH = 0x08
    const val TCP_FIN = 0x01
    const val TCP_RST = 0x04

    fun parseUdpDns(packet: ByteArray, length: Int): UdpDnsQuery? {
        if (length < 28 || length > packet.size) return null
        if ((packet[0].toInt() and 0xF0) != 0x40) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        val totalLength = u16(packet, 2)
        if (totalLength < ihl + 8 || totalLength > length) return null
        if (u8(packet, 9) != PROTO_UDP) return null
        if ((u16(packet, 6) and 0x3FFF) != 0) return null
        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val srcPort = u16(packet, ihl)
        val dstPort = u16(packet, ihl + 2)
        val udpLength = u16(packet, ihl + 4)
        if (udpLength < 8 || ihl + udpLength > totalLength) return null
        val payload = packet.copyOfRange(ihl + 8, ihl + udpLength)
        return UdpDnsQuery(
            srcIp = srcIp,
            srcPort = srcPort,
            dstIp = dstIp,
            dstPort = dstPort,
            payload = payload,
            ipId = u16(packet, 4),
            ttl = u8(packet, 8)
        )
    }

    fun parseTcpDns(packet: ByteArray, length: Int): TcpDnsSegment? {
        if (length < 40 || length > packet.size) return null
        if ((packet[0].toInt() and 0xF0) != 0x40) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 20) return null
        val totalLength = u16(packet, 2)
        if (totalLength < ihl + 20 || totalLength > length) return null
        if (u8(packet, 9) != PROTO_TCP) return null
        if ((u16(packet, 6) and 0x3FFF) != 0) return null
        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        val srcPort = u16(packet, ihl)
        val dstPort = u16(packet, ihl + 2)
        val seq = u32(packet, ihl + 4)
        val ack = u32(packet, ihl + 8)
        val dataOffset = ((u8(packet, ihl + 12) shr 4) * 4)
        if (dataOffset < 20 || ihl + dataOffset > totalLength) return null
        val flags = u8(packet, ihl + 13)
        val window = u16(packet, ihl + 14)
        val payload = packet.copyOfRange(ihl + dataOffset, totalLength)
        return TcpDnsSegment(
            srcIp = srcIp,
            srcPort = srcPort,
            dstIp = dstIp,
            dstPort = dstPort,
            seq = seq,
            ack = ack,
            flags = flags,
            payload = payload,
            window = window,
            ipId = u16(packet, 4),
            ttl = u8(packet, 8)
        )
    }

    fun buildUdpPacket(
        srcIp: ByteArray,
        srcPort: Int,
        dstIp: ByteArray,
        dstPort: Int,
        payload: ByteArray,
        ttl: Int = 64
    ): ByteArray {
        val totalLength = 20 + 8 + payload.size
        val packet = ByteArray(totalLength)
        writeIpv4Header(packet, totalLength, PROTO_UDP, srcIp, dstIp, ttl)
        val off = 20
        writeU16(packet, off, srcPort)
        writeU16(packet, off + 2, dstPort)
        writeU16(packet, off + 4, 8 + payload.size)
        System.arraycopy(payload, 0, packet, off + 8, payload.size)
        val checksum = transportChecksum(srcIp, dstIp, PROTO_UDP, packet, off, 8 + payload.size)
        writeU16(packet, off + 6, if (checksum == 0) 0xFFFF else checksum)
        return packet
    }

    fun buildTcpPacket(
        srcIp: ByteArray,
        srcPort: Int,
        dstIp: ByteArray,
        dstPort: Int,
        seq: Int,
        ack: Int,
        flags: Int,
        payload: ByteArray,
        window: Int = 65535,
        ttl: Int = 64
    ): ByteArray {
        val tcpHeaderLength = 20
        val totalLength = 20 + tcpHeaderLength + payload.size
        val packet = ByteArray(totalLength)
        writeIpv4Header(packet, totalLength, PROTO_TCP, srcIp, dstIp, ttl)
        val off = 20
        writeU16(packet, off, srcPort)
        writeU16(packet, off + 2, dstPort)
        writeU32(packet, off + 4, seq)
        writeU32(packet, off + 8, ack)
        packet[off + 12] = ((tcpHeaderLength / 4) shl 4).toByte()
        packet[off + 13] = flags.toByte()
        writeU16(packet, off + 14, window)
        System.arraycopy(payload, 0, packet, off + tcpHeaderLength, payload.size)
        val checksum = transportChecksum(
            srcIp,
            dstIp,
            PROTO_TCP,
            packet,
            off,
            tcpHeaderLength + payload.size
        )
        writeU16(packet, off + 16, checksum)
        return packet
    }

    fun ipChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) sum += (data[i].toInt() and 0xFF) shl 8
        while ((sum shr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum shr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun transportChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        protocol: Int,
        packet: ByteArray,
        offset: Int,
        length: Int
    ): Int {
        var sum = 0L
        sum += words(srcIp, 0, 4)
        sum += words(dstIp, 0, 4)
        sum += protocol.toLong()
        sum += length.toLong()
        sum += words(packet, offset, length)
        while ((sum shr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum shr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun words(data: ByteArray, offset: Int, length: Int): Long {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) sum += (data[i].toInt() and 0xFF) shl 8
        return sum
    }

    private fun writeIpv4Header(
        packet: ByteArray,
        totalLength: Int,
        protocol: Int,
        srcIp: ByteArray,
        dstIp: ByteArray,
        ttl: Int
    ) {
        packet[0] = 0x45
        writeU16(packet, 2, totalLength)
        writeU16(packet, 6, 0x4000)
        packet[8] = ttl.toByte()
        packet[9] = protocol.toByte()
        System.arraycopy(srcIp, 0, packet, 12, 4)
        System.arraycopy(dstIp, 0, packet, 16, 4)
        writeU16(packet, 10, ipChecksum(packet, 0, 20))
    }

    private fun u8(data: ByteArray, index: Int): Int = data[index].toInt() and 0xFF

    private fun u16(data: ByteArray, index: Int): Int =
        (u8(data, index) shl 8) or u8(data, index + 1)

    private fun u32(data: ByteArray, index: Int): Int =
        (u8(data, index) shl 24) or
            (u8(data, index + 1) shl 16) or
            (u8(data, index + 2) shl 8) or
            u8(data, index + 3)

    private fun writeU16(data: ByteArray, index: Int, value: Int) {
        data[index] = (value shr 8).toByte()
        data[index + 1] = value.toByte()
    }

    private fun writeU32(data: ByteArray, index: Int, value: Int) {
        data[index] = (value shr 24).toByte()
        data[index + 1] = (value shr 16).toByte()
        data[index + 2] = (value shr 8).toByte()
        data[index + 3] = value.toByte()
    }
}
