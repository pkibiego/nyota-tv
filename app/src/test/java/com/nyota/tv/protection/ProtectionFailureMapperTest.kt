package com.nyota.tv.protection

import com.nyota.tv.protection.vpn.protectionStateFor
import com.wireguard.android.backend.BackendException
import org.junit.Assert.assertEquals
import org.junit.Test

class ProtectionFailureMapperTest {
    @Test
    fun mapsBackendFailuresToTruthfulStates() {
        assertEquals(
            ProtectionState.PERMISSION_REQUIRED,
            protectionStateFor(BackendException.Reason.VPN_NOT_AUTHORIZED)
        )
        assertEquals(
            ProtectionState.VPN_CONFLICT,
            protectionStateFor(BackendException.Reason.UNABLE_TO_START_VPN)
        )
        assertEquals(
            ProtectionState.ERROR,
            protectionStateFor(BackendException.Reason.TUN_CREATION_ERROR)
        )
    }
}
