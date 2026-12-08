package com.nyota.tv.protection

import com.nyota.tv.protection.api.ApiException
import com.nyota.tv.protection.api.NyotaControlClient
import com.nyota.tv.protection.api.PairingPoll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class NyotaControlClientTest {
    private var server: ServerSocket? = null

    @After
    fun stop() {
        server?.close()
    }

    private fun serve(body: String, status: Int = 200, expectedAuth: String? = null): String {
        val socket = ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))
        server = socket
        thread(isDaemon = true) {
            runCatching {
                socket.accept().use { client ->
                    val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                    val requestLine = reader.readLine() ?: return@use
                    val headers = generateSequence { reader.readLine() }
                        .takeWhile { it.isNotBlank() }
                        .toList()
                    val auth = headers.firstOrNull { it.startsWith("Authorization:", true) }
                    val authorized = expectedAuth == null ||
                        auth?.substringAfter(":")?.trim() == expectedAuth
                    val code = if (authorized) status else 401
                    val payload = if (authorized) body else """{"detail":"Not authenticated"}"""
                    val bytes = payload.toByteArray()
                    val reason = if (code == 200) "OK" else "Unauthorized"
                    val header = "HTTP/1.1 $code $reason\r\nContent-Type: application/json\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(header.toByteArray())
                    client.getOutputStream().write(bytes)
                    client.getOutputStream().flush()
                    check(requestLine.isNotBlank())
                }
            }
        }
        return "http://127.0.0.1:${socket.localPort}"
    }

    @Test
    fun requestsPairingAndParsesResult() {
        val base = serve(
            """{"code":"K7M4-P9Q2","poll_token":"poll","expires_at":"2026-12-08T21:40:00Z"}"""
        )
        val result = NyotaControlClient(base)
            .requestPairing("Living Room", "key", "0.2.0", "9")
        assertEquals("K7M4-P9Q2", result.code)
        assertEquals("poll", result.pollToken)
    }

    @Test
    fun parsesApprovedPoll() {
        val base = serve(
            """{"status":"approved","enrolment_token":"token","expires_at":"2026-12-08T21:40:00Z"}""",
            expectedAuth = "Bearer poll"
        )
        val result = NyotaControlClient(base).pollPairing("K7M4-P9Q2", "poll")
        assertTrue(result is PairingPoll.Approved)
        assertEquals("token", (result as PairingPoll.Approved).token)
    }

    @Test(expected = ApiException.Unauthorized::class)
    fun maps401ToUnauthorized() {
        val base = serve("""{"detail":"Not authenticated"}""", 401)
        NyotaControlClient(base).fetchConfig("bad")
    }
}
