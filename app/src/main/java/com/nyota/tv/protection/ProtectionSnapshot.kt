package com.nyota.tv.protection

import com.nyota.tv.protection.model.PairingSnapshot

data class ProtectionSnapshot(
    val tunnel: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val dns: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val backend: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val detail: String? = null,
    val lastUpdatedMillis: Long? = null,
    val configVersion: Int? = null,
    val policy: String? = null,
    val assignedAddress: String? = null,
    val endpoint: String? = null,
    val lastHandshakeMillis: Long? = null,
    val lastDnsVerifiedMillis: Long? = null,
    val lastBackendSuccessMillis: Long? = null,
    val pairing: PairingSnapshot = PairingSnapshot(),
    val mode: ProtectionMode = ProtectionMode.NYOTA_PRIVATE
)
