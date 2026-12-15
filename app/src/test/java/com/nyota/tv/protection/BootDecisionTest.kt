package com.nyota.tv.protection

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootDecisionTest {

    @Test
    fun publicModeFollowsPublicAutoConnect() {
        assertTrue(
            BootDecision.shouldStart(
                ProtectionMode.PUBLIC_ADGUARD,
                privateAutoConnect = false,
                publicAutoConnect = true
            )
        )
        assertFalse(
            BootDecision.shouldStart(
                ProtectionMode.PUBLIC_ADGUARD,
                privateAutoConnect = true,
                publicAutoConnect = false
            )
        )
    }

    @Test
    fun privateModeFollowsPrivateAutoConnect() {
        assertTrue(
            BootDecision.shouldStart(
                ProtectionMode.NYOTA_PRIVATE,
                privateAutoConnect = true,
                publicAutoConnect = false
            )
        )
        assertFalse(
            BootDecision.shouldStart(
                ProtectionMode.NYOTA_PRIVATE,
                privateAutoConnect = false,
                publicAutoConnect = true
            )
        )
    }
}
