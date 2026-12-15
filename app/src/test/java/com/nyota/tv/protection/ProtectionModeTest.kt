package com.nyota.tv.protection

import org.junit.Assert.assertEquals
import org.junit.Test

class ProtectionModeTest {

    @Test
    fun freshInstallDefaultsToPublicAdGuard() {
        assertEquals(
            ProtectionMode.PUBLIC_ADGUARD,
            ProtectionModeResolver.initialMode(null, hasPrivateConfig = false)
        )
    }

    @Test
    fun existingPrivateConfigMigratesToPrivate() {
        assertEquals(
            ProtectionMode.NYOTA_PRIVATE,
            ProtectionModeResolver.initialMode(null, hasPrivateConfig = true)
        )
    }

    @Test
    fun savedModeWinsOverConfigPresence() {
        assertEquals(
            ProtectionMode.PUBLIC_ADGUARD,
            ProtectionModeResolver.initialMode("PUBLIC_ADGUARD", hasPrivateConfig = true)
        )
        assertEquals(
            ProtectionMode.NYOTA_PRIVATE,
            ProtectionModeResolver.initialMode("NYOTA_PRIVATE", hasPrivateConfig = false)
        )
    }

    @Test
    fun unknownSavedModeFallsBackToConfigRule() {
        assertEquals(
            ProtectionMode.PUBLIC_ADGUARD,
            ProtectionModeResolver.initialMode("garbage", hasPrivateConfig = false)
        )
        assertEquals(
            ProtectionMode.NYOTA_PRIVATE,
            ProtectionModeResolver.initialMode("", hasPrivateConfig = true)
        )
    }
}
