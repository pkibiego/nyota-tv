package com.nyota.tv.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtectionSnapshotTest {

    @Test
    fun defaultSnapshotIsNotConfiguredEverywhere() {
        val snapshot = NotConfiguredProtectionStatus().snapshot()
        assertEquals(ProtectionState.NOT_CONFIGURED, snapshot.tunnel)
        assertEquals(ProtectionState.NOT_CONFIGURED, snapshot.dns)
        assertEquals(ProtectionState.NOT_CONFIGURED, snapshot.backend)
        assertNull(snapshot.detail)
        assertNull(snapshot.lastUpdatedMillis)
    }

    @Test
    fun statesExposeUserFacingLabels() {
        assertEquals("Not configured", ProtectionState.NOT_CONFIGURED.label)
        assertEquals("Permission required", ProtectionState.PERMISSION_REQUIRED.label)
        assertEquals("VPN conflict", ProtectionState.VPN_CONFLICT.label)
        assertEquals("Connected", ProtectionState.CONNECTED.label)
        assertEquals("Revoked", ProtectionState.REVOKED.label)
    }
}
