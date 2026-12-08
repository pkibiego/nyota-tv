package com.nyota.tv.protection.vpn

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

object DnsProbe {
    fun check(resolver: String, port: Int = 53, timeoutMillis: Int = 3_000): Boolean {
        val id = (System.nanoTime() and 0xFFFF).toInt()
        val query = byteArrayOf(
            (id shr 8).toByte(), id.toByte(),
            0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00, 0x00, 0x01, 0x00, 0x01
        )
        return runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMillis
                val address = InetAddress.getByName(resolver)
                socket.send(DatagramPacket(query, query.size, address, port))
                val response = ByteArray(512)
                val packet = DatagramPacket(response, response.size)
                socket.receive(packet)
                packet.length >= 12 &&
                    response[0] == query[0] &&
                    response[1] == query[1] &&
                    (response[2].toInt() and 0x80) != 0
            }
        }.getOrDefault(false)
    }
}
