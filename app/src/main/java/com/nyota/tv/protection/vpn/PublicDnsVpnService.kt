package com.nyota.tv.protection.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.publicdns.DnsUpstream
import com.nyota.tv.protection.publicdns.PublicDnsRelay
import com.nyota.tv.protection.publicdns.RelayTun
import com.nyota.tv.protection.publicdns.SocketDnsUpstream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket

data class PublicRelayStatus(
    val tunnel: ProtectionState,
    val dns: ProtectionState,
    val detail: String? = null,
    val lastDnsVerifiedMillis: Long? = null
)

/**
 * Local DNS-only VPN relay for Public AdGuard DNS mode. Routes only the two AdGuard public DNS
 * addresses through the tun; every other destination stays outside the VPN.
 */
class PublicDnsVpnService : VpnService() {

    @Volatile
    private var running = false
    private var tunInterface: ParcelFileDescriptor? = null
    private var tunStream: RelayTun? = null
    private var relay: PublicDnsRelay? = null
    private var relayThread: Thread? = null
    private var probeThread: Thread? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastVerifiedAt: Long = 0L
    @Volatile
    private var lastNotifiedAt: Long = 0L
    @Volatile
    private var lastDnsState: ProtectionState = ProtectionState.DISCONNECTED

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRelay()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> startRelay()
        }
        return START_STICKY
    }

    private fun startRelay() {
        if (running) return
        notifyStatus(PublicRelayStatus(ProtectionState.CONNECTING, ProtectionState.DISCONNECTED))

        val descriptor = runCatching {
            val builder = Builder()
                .setSession("Nyota Public DNS")
                .addAddress("10.111.222.1", 32)
                .addDnsServer(UPSTREAM_PRIMARY)
                .addDnsServer(UPSTREAM_SECONDARY)
                .addRoute(UPSTREAM_PRIMARY, 32)
                .addRoute(UPSTREAM_SECONDARY, 32)
                .setMtu(1500)
            builder.setBlocking(true)
            builder.establish()
        }.getOrNull()

        if (descriptor == null) {
            notifyStatus(
                PublicRelayStatus(
                    ProtectionState.ERROR,
                    ProtectionState.DISCONNECTED,
                    "Couldn't start the DNS relay"
                )
            )
            stopSelf()
            return
        }

        tunInterface = descriptor
        running = true
        val upstreams = listOf(
            InetAddress.getByAddress(byteArrayOf(94, 140.toByte(), 14, 14)),
            InetAddress.getByAddress(byteArrayOf(94, 140.toByte(), 15, 15))
        )
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = FileOutputStream(descriptor.fileDescriptor)
        val tun = object : RelayTun {
            override fun read(buffer: ByteArray): Int = input.read(buffer)

            override fun write(packet: ByteArray, length: Int) {
                output.write(packet, 0, length)
            }

            override fun close() {
                runCatching { input.close() }
                runCatching { output.close() }
                runCatching { descriptor.close() }
            }
        }
        tunStream = tun
        val upstream = SocketDnsUpstream { socket ->
            when (socket) {
                is DatagramSocket -> protect(socket)
                is Socket -> protect(socket)
                else -> false
            }
        }
        val newRelay = PublicDnsRelay(
            tun = tun,
            upstream = upstream,
            upstreams = upstreams,
            onRelayed = { markVerified() }
        )
        relay = newRelay
        notifyStatus(
            PublicRelayStatus(
                ProtectionState.CONNECTED,
                ProtectionState.DISCONNECTED,
                lastDnsVerifiedMillis = lastVerifiedAt.takeIf { it > 0 }
            )
        )
        relayThread = Thread({ newRelay.run() }, "nyota-public-dns").apply { start() }
        probeThread = Thread({ probeLoop(upstream, upstreams.first()) }, "nyota-public-dns-probe")
            .apply { start() }
    }

    private fun probeLoop(upstream: DnsUpstream, server: InetAddress) {
        while (running) {
            val relayAlive = relay?.isRunning() == true
            if (!relayAlive) {
                publishDnsState(
                    ProtectionState.ERROR,
                    "DNS relay stopped",
                    lastVerifiedAt.takeIf { it > 0 }
                )
            } else {
                val dnsOk = verify(upstream, server)
                if (running) {
                    if (dnsOk) markVerified(forceNotify = true)
                    else publishDnsState(
                        ProtectionState.ERROR,
                        "DNS check failed",
                        lastVerifiedAt.takeIf { it > 0 }
                    )
                }
            }
            try {
                Thread.sleep(PROBE_INTERVAL_MS)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    private fun verify(upstream: DnsUpstream, server: InetAddress): Boolean {
        val query = syntheticQuery()
        val response = upstream.exchangeUdp(server, 53, query, 2000) ?: return false
        return response.size >= 12 &&
            response[0] == query[0] &&
            response[1] == query[1] &&
            (response[2].toInt() and 0x80) != 0
    }

    private fun syntheticQuery(): ByteArray {
        val id = (System.nanoTime() and 0xFFFF).toInt()
        return byteArrayOf(
            (id shr 8).toByte(), id.toByte(),
            0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            7,
            'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
            'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00, 0x00, 0x01, 0x00, 0x01
        )
    }

    @Synchronized
    private fun markVerified(forceNotify: Boolean = false) {
        if (!running || relay?.isRunning() != true) return
        val now = System.currentTimeMillis()
        lastVerifiedAt = now
        if (!forceNotify &&
            lastDnsState == ProtectionState.CONNECTED &&
            now - lastNotifiedAt < VERIFY_NOTIFY_INTERVAL_MS
        ) {
            return
        }
        publishDnsState(ProtectionState.CONNECTED, null, now)
    }

    private fun publishDnsState(
        dns: ProtectionState,
        detail: String?,
        verifiedAt: Long?
    ) {
        lastDnsState = dns
        lastNotifiedAt = System.currentTimeMillis()
        notifyStatus(
            PublicRelayStatus(
                tunnel = ProtectionState.CONNECTED,
                dns = dns,
                detail = detail,
                lastDnsVerifiedMillis = verifiedAt
            )
        )
    }

    private fun notifyStatus(status: PublicRelayStatus) {
        mainHandler.post { listener?.invoke(status) }
    }

    private fun stopRelay() {
        val wasRunning = running
        running = false
        relay?.stop()
        relay = null
        relayThread?.interrupt()
        relayThread = null
        probeThread?.interrupt()
        probeThread = null
        tunStream?.close()
        tunStream = null
        tunInterface?.let { runCatching { it.close() } }
        tunInterface = null
        lastDnsState = ProtectionState.DISCONNECTED
        if (wasRunning) {
            notifyStatus(PublicRelayStatus(ProtectionState.DISCONNECTED, ProtectionState.DISCONNECTED))
        }
    }

    override fun onRevoke() {
        stopRelay()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopRelay()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.nyota.tv.publicdns.START"
        const val ACTION_STOP = "com.nyota.tv.publicdns.STOP"
        const val UPSTREAM_PRIMARY = "94.140.14.14"
        const val UPSTREAM_SECONDARY = "94.140.15.15"
        const val PROBE_INTERVAL_MS = 60_000L
        const val VERIFY_NOTIFY_INTERVAL_MS = 10_000L

        @Volatile
        var listener: ((PublicRelayStatus) -> Unit)? = null

        fun start(context: Context) {
            context.startService(
                Intent(context, PublicDnsVpnService::class.java).setAction(ACTION_START)
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, PublicDnsVpnService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
