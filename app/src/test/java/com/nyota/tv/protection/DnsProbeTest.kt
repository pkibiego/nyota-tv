package com.nyota.tv.protection

import com.nyota.tv.protection.vpn.DnsProbe
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.concurrent.thread

class DnsProbeTest {

    @Test
    fun validResponseIsReachable() {
        val socket = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            val packet = DatagramPacket(ByteArray(512), 512)
            socket.receive(packet)
            val query = packet.data.copyOf(packet.length)
            val response = query.copyOf()
            response[2] = 0x81.toByte()
            response[3] = 0x80.toByte()
            socket.send(DatagramPacket(response, response.size, packet.socketAddress))
        }
        assertTrue(DnsProbe.check("127.0.0.1", socket.localPort, timeoutMillis = 2_000))
        socket.close()
    }

    @Test
    fun timeoutIsUnreachable() {
        assertFalse(DnsProbe.check("127.0.0.1", 9, timeoutMillis = 200))
    }
}
