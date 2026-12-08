package com.nyota.tv.protection

import com.nyota.tv.protection.api.EnrolmentResult
import com.nyota.tv.protection.api.NyotaApi
import com.nyota.tv.protection.api.PairingCreated
import com.nyota.tv.protection.api.PairingPoll
import com.nyota.tv.protection.config.DeviceIdentityStore
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.protection.model.TunnelConfig
import com.nyota.tv.protection.pairing.PairingCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PairingCoordinatorTest {

    private val api = FakeApi()
    private val store = SecureConfigStore(InMemorySecretStore(), InMemoryCipher())
    private val done = CountDownLatch(1)
    private var last = PairingStatus.IDLE
    private var enrolled: Boolean = false

    private fun coordinator() = PairingCoordinator(
        api = api,
        store = store,
        identity = DeviceIdentityStore(),
        onPairing = {
            last = it.status
            if (it.status == PairingStatus.DENIED) done.countDown()
        },
        onEnrolled = {
            enrolled = true
            done.countDown()
        },
        onError = { done.countDown() }
    )

    @Test
    fun approvedPairingRedeemsAndSavesConfig() {
        api.poll = PairingPoll.Approved("enrolment-token", 0)
        coordinator().start("Living Room", "0.2.0", "9")
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(PairingStatus.APPROVED, last)
        assertTrue(enrolled)
    }

    @Test
    fun deniedPairingCanBeRetried() {
        api.poll = PairingPoll.Denied
        val coordinator = coordinator()
        coordinator.start("Living Room", "0.2.0", "9")
        assertTrue(done.await(5, TimeUnit.SECONDS))
        api.poll = PairingPoll.Pending(System.currentTimeMillis() + 600_000)
        coordinator.start("Living Room", "0.2.0", "9")
        Thread.sleep(300)
        assertEquals(2, api.requests)
        assertEquals(PairingStatus.WAITING_FOR_ADMIN, last)
    }

    @Test
    fun deniedPairingStops() {
        api.poll = PairingPoll.Denied
        coordinator().start("Living Room", "0.2.0", "9")
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(PairingStatus.DENIED, last)
    }

    private class FakeApi : NyotaApi {
        var poll: PairingPoll = PairingPoll.Pending(System.currentTimeMillis() + 600_000)
        var requests = 0

        override fun requestPairing(
            displayName: String,
            publicKey: String,
            appVersion: String,
            androidVersion: String
        ): PairingCreated {
            requests++
            return PairingCreated("K7M4-P9Q2", "poll", System.currentTimeMillis() + 600_000)
        }

        override fun pollPairing(code: String, pollToken: String) = poll

        override fun redeem(
            token: String,
            displayName: String,
            publicKey: String,
            appVersion: String,
            androidVersion: String
        ) = EnrolmentResult(
            "api-token",
            TunnelConfig(
                "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
                "nyota.tands.co.ke:51821",
                "10.67.0.2/32",
                "10.67.0.1",
                "10.67.0.1/32",
                25,
                1,
                "aggressive"
            )
        )

        override fun fetchConfig(apiToken: String) =
            redeem("", "", "", "", "").config

        override fun sendHeartbeat(apiToken: String, vpnState: String, dnsState: String) = 1
    }
}
