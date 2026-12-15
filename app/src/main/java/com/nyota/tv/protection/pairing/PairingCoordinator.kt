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
    private val pollMillis: Long = 3_000,
    private val redeemRetryMillis: Long = 2_000
) {
    private companion object {
        const val REDEEM_ATTEMPTS = 3
    }
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "nyota-pairing").apply { isDaemon = true }
    }
    private val cancelled = AtomicBoolean(false)
    private val running = AtomicBoolean(false)

    fun start(displayName: String, appVersion: String, androidVersion: String) {
        if (!running.compareAndSet(false, true)) return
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
            }.onFailure {
                running.set(false)
                onError("Couldn't reach the protection server. Check the TV's internet connection and try again.")
            }
        }
    }

    fun resume() {
        val pending = store.loadPending() ?: return
        if (!running.compareAndSet(false, true)) return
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
        running.set(false)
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
                is PairingPoll.Pending -> onPairing(
                    PairingSnapshot(
                        pending.code,
                        PairingStatus.WAITING_FOR_ADMIN,
                        pending.expiresAtMillis
                    )
                )
                is PairingPoll.Approved -> {
                    redeem(pending, result.token)
                    return
                }
                PairingPoll.Delivered -> {
                    running.set(false)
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
                    running.set(false)
                    store.clearPending()
                    onPairing(PairingSnapshot(status = PairingStatus.DENIED))
                    return
                }
                PairingPoll.Expired -> {
                    running.set(false)
                    store.clearPending()
                    onPairing(PairingSnapshot(status = PairingStatus.EXPIRED))
                    return
                }
            }
            Thread.sleep(pollMillis)
        }
        running.set(false)
        if (!cancelled.get()) {
            store.clearPending()
            onPairing(PairingSnapshot(status = PairingStatus.EXPIRED))
        }
    }

    /**
     * Redeems the enrolment token, tolerating a lost response.
     *
     * If the server consumed the token but the reply never arrived, retrying with the same
     * token can only fail; the server re-delivers a fresh one for an approved pairing, so a
     * failed attempt re-polls first and tries again with whatever token came back.
     */
    private fun redeem(pending: PendingPairing, token: String) {
        var current = token
        for (attempt in 1..REDEEM_ATTEMPTS) {
            val outcome = runCatching { redeemOnce(pending, current) }
            if (outcome.isSuccess) {
                val stored = outcome.getOrThrow()
                running.set(false)
                onPairing(
                    PairingSnapshot(
                        pending.code,
                        PairingStatus.APPROVED,
                        pending.expiresAtMillis
                    )
                )
                onEnrolled(stored)
                return
            }
            if (attempt == REDEEM_ATTEMPTS) break
            Thread.sleep(redeemRetryMillis)
            refreshedToken(pending)?.let { current = it }
        }
        running.set(false)
        onError("Could not complete enrolment")
    }

    private fun redeemOnce(pending: PendingPairing, token: String): StoredProtection {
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
        return stored
    }

    private fun refreshedToken(pending: PendingPairing): String? =
        runCatching { api.pollPairing(pending.code, pending.pollToken) }
            .getOrNull()
            .let { polled -> (polled as? PairingPoll.Approved)?.token }
}
