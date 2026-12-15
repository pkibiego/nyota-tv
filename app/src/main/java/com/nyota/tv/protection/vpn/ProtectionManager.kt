package com.nyota.tv.protection.vpn

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nyota.tv.BuildConfig
import com.nyota.tv.protection.ProtectionMode
import com.nyota.tv.protection.ProtectionModeResolver
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.api.ApiException
import com.nyota.tv.protection.api.NyotaApi
import com.nyota.tv.protection.api.NyotaControlClient
import com.nyota.tv.protection.config.DeviceIdentityStore
import com.nyota.tv.protection.config.ProtectionModeStore
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.ConfigValidator
import com.nyota.tv.protection.model.PairingSnapshot
import com.nyota.tv.protection.model.StoredProtection
import com.nyota.tv.protection.model.TunnelConfig
import com.nyota.tv.protection.pairing.PairingCoordinator
import com.wireguard.android.backend.Backend
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.config.InetEndpoint
import com.wireguard.config.InetNetwork
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import com.wireguard.crypto.Key
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class ProtectionManager(context: Context) {
    private val appContext = context.applicationContext
    private val store = SecureConfigStore(appContext)
    private val identity = DeviceIdentityStore()
    private val modeStore = ProtectionModeStore(appContext)
    val api: NyotaApi = NyotaControlClient(BuildConfig.NYOTA_API_BASE_URL)
    private val backend: Backend by lazy { GoBackend(appContext) }
    private val tunnel = NyotaTunnel { refreshState() }
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val listeners = CopyOnWriteArrayList<(ProtectionSnapshot) -> Unit>()
    private val generation = AtomicInteger(0)
    // Written from the executor, the main handler and service threads; read from all of
    // them (and from MainActivity on the UI thread). Volatile gives each field a safe
    // publish and a consistent read without adding lock contention to the UI path.
    @Volatile
    private var pairingSnapshot = PairingSnapshot()

    @Volatile
    private var snapshot = ProtectionSnapshot()

    /** Serialises the read-modify-write in [publish] and the pairing snapshot updates. */
    private val stateLock = Any()

    init {
        val stored = store.load()
        val initialMode = ProtectionModeResolver.initialMode(
            modeStore.savedMode(),
            stored != null
        )
        if (modeStore.savedMode() != initialMode.name) modeStore.saveMode(initialMode)
        snapshot = when {
            initialMode == ProtectionMode.PUBLIC_ADGUARD ->
                publicSnapshot(ProtectionState.DISCONNECTED, ProtectionState.DISCONNECTED)
            stored != null -> ProtectionSnapshot(
                tunnel = ProtectionState.DISCONNECTED,
                backend = ProtectionState.NOT_CONFIGURED,
                configVersion = stored.config.configVersion,
                policy = stored.config.policy,
                assignedAddress = stored.config.address,
                endpoint = stored.config.endpoint,
                mode = ProtectionMode.NYOTA_PRIVATE
            )
            // A transient read failure keeps the stored identity; say so instead of
            // pretending the TV was never set up.
            store.lastLoadError != null -> ProtectionSnapshot(
                tunnel = ProtectionState.ERROR,
                detail = "Saved protection couldn't be opened. It has been kept and will be retried.",
                mode = ProtectionMode.NYOTA_PRIVATE
            )
            else -> ProtectionSnapshot(mode = ProtectionMode.NYOTA_PRIVATE)
        }
        PublicDnsVpnService.listener = { status -> applyPublicStatus(status) }
    }

    val coordinator = PairingCoordinator(
        api = api,
        store = store,
        identity = identity,
        onPairing = { pairing ->
            if (snapshot.mode == ProtectionMode.NYOTA_PRIVATE) {
                synchronized(stateLock) { pairingSnapshot = pairing }
                publish(snapshot())
            }
        },
        onEnrolled = {
            if (snapshot.mode == ProtectionMode.NYOTA_PRIVATE) {
                publish(
                    ProtectionSnapshot(
                        tunnel = ProtectionState.DISCONNECTED,
                        backend = ProtectionState.CONNECTED,
                        mode = ProtectionMode.NYOTA_PRIVATE
                    )
                )
            }
        },
        onError = { detail ->
            if (snapshot.mode == ProtectionMode.NYOTA_PRIVATE) {
                publish(
                    snapshot.copy(
                        tunnel = ProtectionState.ERROR,
                        detail = detail
                    )
                )
            }
        }
    )

    fun snapshot(): ProtectionSnapshot = snapshot

    fun addListener(listener: (ProtectionSnapshot) -> Unit) {
        listeners.add(listener)
        listener(snapshot)
    }

    fun removeListener(listener: (ProtectionSnapshot) -> Unit) {
        listeners.remove(listener)
    }

    fun registerAlwaysOnCallback() {
        GoBackend.setAlwaysOnCallback {
            ProtectionService.start(appContext)
        }
    }

    fun pair(displayName: String) {
        if (snapshot.mode != ProtectionMode.NYOTA_PRIVATE) return
        coordinator.start(
            displayName,
            BuildConfig.VERSION_NAME,
            android.os.Build.VERSION.RELEASE ?: "unknown"
        )
    }

    fun resumePairing() {
        if (snapshot.mode != ProtectionMode.NYOTA_PRIVATE) return
        coordinator.resume()
    }

    fun cancelPairing() = coordinator.cancel()

    fun connect() = connect(force = false)

    private fun connect(force: Boolean) {
        if (snapshot.mode == ProtectionMode.PUBLIC_ADGUARD) {
            if (!force && (snapshot.tunnel == ProtectionState.CONNECTING ||
                    snapshot.tunnel == ProtectionState.CONNECTED)
            ) {
                return
            }
            modeStore.savePublicAutoConnect(true)
            publish(
                publicSnapshot(
                    ProtectionState.CONNECTING,
                    ProtectionState.DISCONNECTED,
                    verifiedAt = snapshot.lastDnsVerifiedMillis
                )
            )
            PublicDnsVpnService.start(appContext)
            return
        }
        connectPrivate(force)
    }

    private fun connectPrivate(force: Boolean) {
        if (snapshot.tunnel == ProtectionState.REVOKED) return
        if (!force && (snapshot.tunnel == ProtectionState.CONNECTING ||
                snapshot.tunnel == ProtectionState.CONNECTED)
        ) {
            return
        }
        val stored = store.load() ?: run {
            publish(ProtectionSnapshot(tunnel = ProtectionState.NOT_CONFIGURED))
            return
        }
        val problem = ConfigValidator.validate(stored.config)
        if (problem != null) {
            // Do not arm autoConnect for a config that cannot be used: a reboot would then
            // try to connect with the same broken config on every boot.
            publish(
                ProtectionSnapshot(
                    tunnel = ProtectionState.ERROR,
                    backend = ProtectionState.ERROR,
                    detail = problem
                )
            )
            return
        }
        store.save(stored.copy(autoConnect = true))
        publish(snapshot.copy(tunnel = ProtectionState.CONNECTING, detail = null))
        val operation = generation.get()
        executor.execute {
            if (generation.get() != operation) return@execute
            runCatching {
                backend.setState(tunnel, Tunnel.State.UP, buildConfig(stored))
                waitForHandshake(stored.config)
            }.onFailure { error ->
                val reason = (error as? BackendException)?.reason
                val state = protectionStateFor(reason)
                publish(
                    snapshot.copy(
                        tunnel = state,
                        detail = when (state) {
                            ProtectionState.PERMISSION_REQUIRED -> "VPN permission is required"
                            ProtectionState.VPN_CONFLICT -> "Another VPN is active"
                            else -> "Could not start the tunnel"
                        }
                    )
                )
            }
        }
    }

    fun disconnect() {
        if (snapshot.mode == ProtectionMode.PUBLIC_ADGUARD) {
            modeStore.savePublicAutoConnect(false)
            PublicDnsVpnService.stop(appContext)
            publish(publicSnapshot(ProtectionState.DISCONNECTED, ProtectionState.DISCONNECTED))
            return
        }
        disconnectPrivate()
    }

    private fun disconnectPrivate() {
        val operation = generation.incrementAndGet()
        store.load()?.let { store.save(it.copy(autoConnect = false)) }
        publish(snapshot.copy(tunnel = ProtectionState.DISCONNECTING, detail = null))
        executor.execute {
            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
            if (generation.get() != operation) return@execute
            publish(
                snapshot.copy(
                    tunnel = ProtectionState.DISCONNECTED,
                    dns = ProtectionState.DISCONNECTED
                )
            )
        }
    }

    fun reset(onComplete: (() -> Unit)? = null) {
        val operation = generation.incrementAndGet()
        coordinator.cancel()
        PublicDnsVpnService.stop(appContext)
        modeStore.savePublicAutoConnect(false)
        publish(snapshot.copy(tunnel = ProtectionState.DISCONNECTING, detail = null))
        executor.execute {
            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
            if (generation.get() != operation) return@execute
            store.clear()
            store.clearPending()
            identity.clear()
            modeStore.saveMode(ProtectionMode.PUBLIC_ADGUARD)
            synchronized(stateLock) { pairingSnapshot = PairingSnapshot() }
            publish(publicSnapshot(ProtectionState.DISCONNECTED, ProtectionState.DISCONNECTED))
            onComplete?.let { handler.post(it) }
        }
    }

    fun rePair(displayName: String) {
        if (snapshot.mode != ProtectionMode.NYOTA_PRIVATE) return
        reset { pair(displayName) }
    }

    fun switchToPublic() {
        coordinator.cancel()
        modeStore.saveMode(ProtectionMode.PUBLIC_ADGUARD)
        modeStore.savePublicAutoConnect(false)
        store.load()?.let { store.save(it.copy(autoConnect = false)) }
        synchronized(stateLock) { pairingSnapshot = PairingSnapshot() }
        publish(publicSnapshot(ProtectionState.DISCONNECTED, ProtectionState.DISCONNECTED))
        executor.execute {
            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
        }
    }

    fun switchToPrivate() {
        PublicDnsVpnService.stop(appContext)
        modeStore.savePublicAutoConnect(false)
        modeStore.saveMode(ProtectionMode.NYOTA_PRIVATE)
        val stored = store.load()
        if (stored != null) {
            publish(
                ProtectionSnapshot(
                    tunnel = ProtectionState.DISCONNECTED,
                    backend = ProtectionState.NOT_CONFIGURED,
                    configVersion = stored.config.configVersion,
                    policy = stored.config.policy,
                    assignedAddress = stored.config.address,
                    endpoint = stored.config.endpoint,
                    mode = ProtectionMode.NYOTA_PRIVATE
                )
            )
        } else {
            publish(ProtectionSnapshot(mode = ProtectionMode.NYOTA_PRIVATE))
        }
    }

    fun hasPrivateConfig(): Boolean = store.load() != null

    fun syncConfig() {
        if (snapshot.mode != ProtectionMode.NYOTA_PRIVATE) return
        val stored = store.load() ?: return
        val operation = generation.get()
        executor.execute {
            runCatching { api.fetchConfig(stored.apiToken) }
                .onSuccess { fresh ->
                    if (generation.get() != operation) return@onSuccess
                    if (fresh.configVersion != stored.config.configVersion) {
                        val problem = ConfigValidator.validate(fresh)
                        if (problem == null) {
                            store.save(stored.copy(config = fresh))
                            connectPrivate(force = true)
                        }
                    }
                    publish(
                        snapshot.copy(
                            backend = ProtectionState.CONNECTED,
                            lastBackendSuccessMillis = System.currentTimeMillis()
                        )
                    )
                }
                .onFailure { error ->
                    if (generation.get() != operation) return@onFailure
                    val revoked = error is ApiException.Unauthorized
                    if (revoked) {
                        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                        store.load()?.let { store.save(it.copy(autoConnect = false)) }
                    }
                    publish(
                        snapshot.copy(
                            backend = if (revoked) ProtectionState.REVOKED else ProtectionState.ERROR,
                            tunnel = if (revoked) ProtectionState.REVOKED else snapshot.tunnel,
                            detail = if (revoked) "Device revoked" else "Backend unavailable"
                        )
                    )
                }
        }
    }

    private fun buildConfig(stored: StoredProtection): Config =
        Config.Builder()
            .setInterface(
                Interface.Builder()
                    .addAddress(InetNetwork.parse(stored.config.address))
                    .addDnsServer(InetAddress.getByName(stored.config.dns))
                    .parsePrivateKey(stored.privateKey)
                    .build()
            )
            .addPeer(
                Peer.Builder()
                    .addAllowedIp(InetNetwork.parse(stored.config.allowedIps))
                    .setEndpoint(InetEndpoint.parse(stored.config.endpoint))
                    .parsePublicKey(stored.config.serverPublicKey)
                    .setPersistentKeepalive(stored.config.persistentKeepalive)
                    .build()
            )
            .build()

    private fun waitForHandshake(config: TunnelConfig) {
        repeat(20) {
            val peer = runCatching {
                backend.getStatistics(tunnel).peer(Key.fromBase64(config.serverPublicKey))
            }.getOrNull()
            val handshake = peer?.latestHandshakeEpochMillis() ?: 0L
            if (handshake > 0 && System.currentTimeMillis() - handshake < 180_000) {
                val dnsOk = DnsProbe.check(config.dns)
                publish(
                    snapshot.copy(
                        tunnel = ProtectionState.CONNECTED,
                        dns = if (dnsOk) ProtectionState.CONNECTED else ProtectionState.ERROR,
                        backend = snapshot.backend,
                        detail = if (dnsOk) null else "DNS check failed",
                        lastHandshakeMillis = handshake,
                        lastDnsVerifiedMillis = if (dnsOk) System.currentTimeMillis() else null,
                        configVersion = config.configVersion,
                        policy = config.policy,
                        assignedAddress = config.address,
                        endpoint = config.endpoint
                    )
                )
                return
            }
            Thread.sleep(1_000)
        }
        runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
        publish(
            snapshot.copy(
                tunnel = ProtectionState.ERROR,
                dns = ProtectionState.DISCONNECTED,
                detail = "Tunnel handshake timed out"
            )
        )
        // With the tunnel down, the API host resolves through the TV's normal
        // DNS again. This lets a revoked device receive its 401 instead of
        // failing DNS forever through a dead resolver route.
        syncConfig()
    }

    fun recheckDns() {
        val stored = store.load() ?: return
        if (snapshot.tunnel != ProtectionState.CONNECTED) return
        val operation = generation.get()
        executor.execute {
            if (generation.get() != operation) return@execute
            val ok = DnsProbe.check(stored.config.dns)
            publish(
                snapshot.copy(
                    dns = if (ok) ProtectionState.CONNECTED else ProtectionState.ERROR,
                    lastDnsVerifiedMillis = if (ok) System.currentTimeMillis() else null,
                    detail = if (ok) null else "DNS check failed"
                )
            )
        }
    }

    fun noteBackendSuccess() {
        if (snapshot.tunnel == ProtectionState.REVOKED) return
        publish(
            snapshot.copy(
                backend = ProtectionState.CONNECTED,
                lastBackendSuccessMillis = System.currentTimeMillis()
            )
        )
    }

    fun noteBackendFailure() {
        if (snapshot.tunnel == ProtectionState.REVOKED) return
        publish(snapshot.copy(backend = ProtectionState.ERROR, detail = "Backend unavailable"))
    }

    private fun applyPublicStatus(status: PublicRelayStatus) {
        if (snapshot.mode != ProtectionMode.PUBLIC_ADGUARD) return
        publish(
            publicSnapshot(
                tunnel = status.tunnel,
                dns = status.dns,
                detail = status.detail,
                verifiedAt = status.lastDnsVerifiedMillis ?: snapshot.lastDnsVerifiedMillis
            )
        )
    }

    private fun publicSnapshot(
        tunnel: ProtectionState,
        dns: ProtectionState,
        detail: String? = null,
        verifiedAt: Long? = null
    ): ProtectionSnapshot = ProtectionSnapshot(
        tunnel = tunnel,
        dns = dns,
        backend = ProtectionState.NOT_CONFIGURED,
        detail = detail,
        lastDnsVerifiedMillis = verifiedAt,
        mode = ProtectionMode.PUBLIC_ADGUARD
    )

    private fun refreshState() {
        if (snapshot.mode != ProtectionMode.NYOTA_PRIVATE) return
        val stored = store.load()
        if (stored == null) {
            publish(ProtectionSnapshot())
            return
        }
        val state = runCatching { backend.getState(tunnel) }.getOrDefault(Tunnel.State.DOWN)
        publish(
            snapshot.copy(
                tunnel = if (state == Tunnel.State.UP) {
                    ProtectionState.CONNECTED
                } else {
                    ProtectionState.DISCONNECTED
                },
                configVersion = stored.config.configVersion,
                policy = stored.config.policy,
                assignedAddress = stored.config.address,
                endpoint = stored.config.endpoint
            )
        )
    }

    private fun publish(next: ProtectionSnapshot) {
        val published = synchronized(stateLock) {
            next.copy(
                lastUpdatedMillis = System.currentTimeMillis(),
                pairing = if (next.mode == ProtectionMode.PUBLIC_ADGUARD) {
                    PairingSnapshot()
                } else {
                    pairingSnapshot
                }
            ).also { snapshot = it }
        }
        handler.post { listeners.forEach { it(published) } }
    }
}
