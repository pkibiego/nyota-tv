package com.nyota.tv.protection.pairing

import com.nyota.tv.BuildConfig
import com.nyota.tv.protection.api.ApiException
import com.nyota.tv.protection.api.NyotaApi
import com.nyota.tv.protection.api.PairingPoll
import com.nyota.tv.protection.config.DeviceIdentityStore
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.ConfigValidator
import com.nyota.tv.protection.model.PairingSnapshot
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.protection.model.PendingPairing
import com.nyota.tv.protection.model.StoredProtection
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class PairingCoordinator(
    private val api: NyotaApi,
    private val store: SecureConfigStore,
    private val identity: DeviceIdentityStore,
    private val onPairing: (PairingSnapshot) -> Unit,
    private val onEnrolled: (StoredProtection) -> Unit,
    private val onError: (String) -> Unit,
    private val pollMillis: Long = 3_000
) {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "nyota-pairing").apply { isDaemon = true }
    }
    private val cancelled = AtomicBoolean(false)

    fun start(displayName: String, appVersion: String, androidVersion: String) {
        cancelled.set(false)
        executor.execute {
            runCatching {
                onPairing(PairingSnapshot(status = PairingStatus.REQUESTING))
                val pair = identity.keyPair()
                val created = api.requestPairing(
                    displayName,
                    pair.publicKey.toBase64(),
                    appVersion,
                    androidVersion
                )
                val pending = PendingPairing(
                    created.code,
                    created.pollToken,
                    pair.privateKey.toBase64(),
                    displayName,
                    created.expiresAtMillis
                )
                store.savePending(pending)
                onPairing(
                    PairingSnapshot(
                        created.code,
                        PairingStatus.WAITING_FOR_ADMIN,
                        created.expiresAtMillis
                    )
                )
                poll(pending)
            }.onFailure { onError("Could not request a pairing code") }
        }
    }

    fun resume() {
        val pending = store.loadPending() ?: return
        if (pending.expiresAtMillis <= System.currentTimeMillis()) {
            store.clearPending()
            onPairing(PairingSnapshot(status = PairingStatus.EXPIRED))
            return
        }
        cancelled.set(false)
        executor.execute { poll(pending) }
    }

    fun cancel() {
        cancelled.set(true)
        store.clearPending()
        onPairing(PairingSnapshot(status = PairingStatus.IDLE))
    }

    private fun poll(pending: PendingPairing) {
        while (!cancelled.get() && System.currentTimeMillis() < pending.expiresAtMillis) {
            val polled = runCatching {
                api.pollPairing(pending.code, pending.pollToken)
            }
            if (polled.isFailure) {
                onPairing(
                    PairingSnapshot(
                        pending.code,
                        PairingStatus.WAITING_FOR_ADMIN,
                        pending.expiresAtMillis
                    )
                )
                Thread.sleep(pollMillis)
                continue
            }
            when (val result = polled.getOrThrow()) {
                is PairingPoll.Pending -> Unit
                is PairingPoll.Approved -> {
                    redeem(pending, result.token)
                    return
                }
                PairingPoll.Delivered -> {
                    store.clearPending()
                    onPairing(
                        PairingSnapshot(
                            status = PairingStatus.EXPIRED,
                            detail = "Approval delivery expired"
                        )
                    )
                    return
                }
                PairingPoll.Denied -> {
                    store.clearPending()
                    onPairing(PairingSnapshot(status = PairingStatus.DENIED))
                    return
                }
                PairingPoll.Expired -> {
                    store.clearPending()
                    onPairing(PairingSnapshot(status = PairingStatus.EXPIRED))
                    return
                }
            }
            Thread.sleep(pollMillis)
        }
        if (!cancelled.get()) {
            store.clearPending()
            onPairing(PairingSnapshot(status = PairingStatus.EXPIRED))
        }
    }

    private fun redeem(pending: PendingPairing, token: String) {
        runCatching {
            val keyPair = KeyPair(Key.fromBase64(pending.privateKey))
            val result = api.redeem(
                token,
                pending.displayName,
                keyPair.publicKey.toBase64(),
                BuildConfig.VERSION_NAME,
                android.os.Build.VERSION.RELEASE ?: "unknown"
            )
            val problem = ConfigValidator.validate(result.config)
            if (problem != null) throw IllegalStateException(problem)
            val stored = StoredProtection(
                apiToken = result.apiToken,
                privateKey = pending.privateKey,
                config = result.config,
                autoConnect = true
            )
            store.save(stored)
            store.clearPending()
            onPairing(
                PairingSnapshot(
                    pending.code,
                    PairingStatus.APPROVED,
                    pending.expiresAtMillis
                )
            )
            onEnrolled(stored)
        }.onFailure { onError("Could not complete enrolment") }
    }
}
