package com.nyota.tv.protection

import com.nyota.tv.protection.model.ConfigValidator
import com.nyota.tv.protection.model.TunnelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProtectionModelTest {

    private fun config(
        allowedIps: String = "10.67.0.1/32",
        dns: String = "10.67.0.1"
    ) = TunnelConfig(
        serverPublicKey = "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
        endpoint = "nyota.tands.co.ke:51821",
        address = "10.67.0.2/32",
        dns = dns,
        allowedIps = allowedIps,
        persistentKeepalive = 25,
        configVersion = 1,
        policy = "aggressive"
    )

    @Test
    fun acceptsDnsOnlyConfig() {
        assertNull(ConfigValidator.validate(config()))
    }

    @Test
    fun rejectsFullTunnelAndMismatchedDns() {
        assertNotNull(ConfigValidator.validate(config(allowedIps = "0.0.0.0/0")))
        assertNotNull(ConfigValidator.validate(config(dns = "1.1.1.1")))
    }

    @Test
    fun rejectsBadAddressAndEndpoint() {
        assertNotNull(ConfigValidator.validate(config().copy(address = "10.67.0.2/24")))
        assertNotNull(ConfigValidator.validate(config().copy(endpoint = "no-port")))
    }

    @Test
    fun revokedHasLabel() {
        assertEquals("Revoked", ProtectionState.REVOKED.label)
    }
}
