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
        pairing: PairingSnapshot = PairingSnapshot()
    ) = ProtectionSnapshot(
        tunnel = tunnel,
        dns = dns,
        backend = backend,
        lastDnsVerifiedMillis = dnsAt,
        lastBackendSuccessMillis = backendAt,
        pairing = pairing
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
        assertEquals("VPN connected — DNS filtering needs attention", summary.title)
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
}
