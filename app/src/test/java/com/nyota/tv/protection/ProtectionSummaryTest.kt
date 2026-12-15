package com.nyota.tv.protection

import com.nyota.tv.protection.model.PairingSnapshot
import com.nyota.tv.protection.model.PairingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionSummaryTest {
    private val now = 1_000_000L

    private fun snapshot(
        tunnel: ProtectionState,
        dns: ProtectionState = ProtectionState.NOT_CONFIGURED,
        backend: ProtectionState = ProtectionState.NOT_CONFIGURED,
        dnsAt: Long? = null,
        backendAt: Long? = null,
        pairing: PairingSnapshot = PairingSnapshot(),
        mode: ProtectionMode = ProtectionMode.NYOTA_PRIVATE
    ) = ProtectionSnapshot(
        tunnel = tunnel,
        dns = dns,
        backend = backend,
        lastDnsVerifiedMillis = dnsAt,
        lastBackendSuccessMillis = backendAt,
        pairing = pairing,
        mode = mode
    )

    @Test
    fun healthyTunnelAndDnsIsActive() {
        val summary = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.CONNECTED,
                ProtectionState.CONNECTED,
                ProtectionState.CONNECTED,
                dnsAt = now - 1_000,
                backendAt = now - 1_000
            ),
            now
        )
        assertEquals(ProtectionTone.SUCCESS, summary.tone)
        assertEquals("DNS protection is active", summary.title)
    }

    @Test
    fun tunnelWithoutDnsIsNotPresentedAsProtected() {
        val summary = ProtectionSummaryPolicy.summarize(
            snapshot(ProtectionState.CONNECTED, ProtectionState.ERROR),
            now
        )
        assertEquals(ProtectionTone.WARNING, summary.tone)
        assertEquals("DNS protection needs attention", summary.title)
    }

    @Test
    fun staleDnsIsNotGreen() {
        val summary = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.CONNECTED,
                ProtectionState.CONNECTED,
                ProtectionState.CONNECTED,
                dnsAt = now - ProtectionSummaryPolicy.DNS_FRESH_MILLIS - 1,
                backendAt = now
            ),
            now
        )
        assertEquals(ProtectionTone.WARNING, summary.tone)
    }

    @Test
    fun backendOutageDoesNotHideHealthyDns() {
        val summary = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.CONNECTED,
                ProtectionState.CONNECTED,
                ProtectionState.ERROR,
                dnsAt = now,
                backendAt = null
            ),
            now
        )
        assertEquals(ProtectionTone.WARNING, summary.tone)
        assertEquals("DNS protection is working", summary.title)
    }

    @Test
    fun pairingTerminalStatesOfferRecovery() {
        listOf(PairingStatus.DENIED, PairingStatus.EXPIRED).forEach { status ->
            val summary = ProtectionSummaryPolicy.summarize(
                snapshot(ProtectionState.NOT_CONFIGURED, pairing = PairingSnapshot(status = status)),
                now
            )
            assertEquals(ProtectionAction.PAIR, summary.action)
        }
    }

    @Test
    fun dnsFilteringCountsAsActiveOnlyWithAFreshVerifiedProbe() {
        assertTrue(
            "tunnel + fresh DNS probe means hiding the home protection card",
            ProtectionSummaryPolicy.isDnsFilteringActive(
                snapshot(
                    ProtectionState.CONNECTED,
                    ProtectionState.CONNECTED,
                    ProtectionState.CONNECTED,
                    dnsAt = now - 1_000,
                    backendAt = now
                ),
                now
            )
        )
        assertFalse(
            "stale DNS probe must keep the card visible",
            ProtectionSummaryPolicy.isDnsFilteringActive(
                snapshot(
                    ProtectionState.CONNECTED,
                    ProtectionState.CONNECTED,
                    ProtectionState.CONNECTED,
                    dnsAt = now - ProtectionSummaryPolicy.DNS_FRESH_MILLIS - 1
                ),
                now
            )
        )
        assertFalse(
            "tunnel down is never active",
            ProtectionSummaryPolicy.isDnsFilteringActive(
                snapshot(
                    ProtectionState.DISCONNECTED,
                    ProtectionState.CONNECTED,
                    ProtectionState.CONNECTED,
                    dnsAt = now
                ),
                now
            )
        )
        assertFalse(
            "dns failure is never active",
            ProtectionSummaryPolicy.isDnsFilteringActive(
                snapshot(
                    ProtectionState.CONNECTED,
                    ProtectionState.ERROR,
                    ProtectionState.CONNECTED,
                    dnsAt = now
                ),
                now
            )
        )
        assertFalse(
            "no probe yet is never active",
            ProtectionSummaryPolicy.isDnsFilteringActive(
                snapshot(ProtectionState.CONNECTED, ProtectionState.CONNECTED),
                now
            )
        )
    }

    @Test
    fun revokedDoesNotOfferConnect() {
        val summary = ProtectionSummaryPolicy.summarize(snapshot(ProtectionState.REVOKED), now)
        assertEquals(ProtectionAction.RE_PAIR, summary.action)
    }

    @Test
    fun publicOffStateOffersConnectWithNoAccount() {
        val summary = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.DISCONNECTED,
                ProtectionState.DISCONNECTED,
                mode = ProtectionMode.PUBLIC_ADGUARD
            ),
            now
        )
        assertEquals("DNS protection is off", summary.title)
        assertEquals(ProtectionAction.CONNECT, summary.action)
        assertEquals(ProtectionTone.NEUTRAL, summary.tone)
        assertTrue(summary.detail.contains("No account needed"))
    }

    @Test
    fun publicConnectedAndVerifiedIsActive() {
        val summary = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.CONNECTED,
                ProtectionState.CONNECTED,
                dnsAt = now - 1_000,
                mode = ProtectionMode.PUBLIC_ADGUARD
            ),
            now
        )
        assertEquals("AdGuard DNS protection is active", summary.title)
        assertEquals(ProtectionAction.NONE, summary.action)
        assertEquals(ProtectionTone.SUCCESS, summary.tone)
    }

    @Test
    fun publicStaleDnsIsNotGreen() {
        val summary = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.CONNECTED,
                ProtectionState.CONNECTED,
                dnsAt = now - ProtectionSummaryPolicy.DNS_FRESH_MILLIS - 1,
                mode = ProtectionMode.PUBLIC_ADGUARD
            ),
            now
        )
        assertEquals("DNS protection needs attention", summary.title)
        assertEquals(ProtectionAction.RETRY, summary.action)
        assertEquals(ProtectionTone.WARNING, summary.tone)
    }

    @Test
    fun publicConflictAndErrorOfferRetry() {
        val conflict = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.VPN_CONFLICT,
                mode = ProtectionMode.PUBLIC_ADGUARD
            ),
            now
        )
        assertEquals(ProtectionAction.RETRY, conflict.action)
        assertEquals(ProtectionTone.WARNING, conflict.tone)

        val error = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.ERROR,
                mode = ProtectionMode.PUBLIC_ADGUARD
            ).copy(detail = "Relay stopped"),
            now
        )
        assertEquals("Relay stopped", error.detail)
        assertEquals(ProtectionAction.RETRY, error.action)
        assertEquals(ProtectionTone.ERROR, error.tone)
    }

    @Test
    fun publicModeIgnoresPrivatePairingState() {
        val summary = ProtectionSummaryPolicy.summarize(
            snapshot(
                ProtectionState.DISCONNECTED,
                ProtectionState.DISCONNECTED,
                pairing = PairingSnapshot(status = PairingStatus.DENIED),
                mode = ProtectionMode.PUBLIC_ADGUARD
            ),
            now
        )
        assertEquals("DNS protection is off", summary.title)
        assertEquals(ProtectionAction.CONNECT, summary.action)
    }

    @Test
    fun publicModeIsDnsActiveUsesSameFreshnessRule() {
        assertTrue(
            ProtectionSummaryPolicy.isDnsFilteringActive(
                snapshot(
                    ProtectionState.CONNECTED,
                    ProtectionState.CONNECTED,
                    dnsAt = now - 1_000,
                    mode = ProtectionMode.PUBLIC_ADGUARD
                ),
                now
            )
        )
    }
}
