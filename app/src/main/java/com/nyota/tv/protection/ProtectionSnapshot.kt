package com.nyota.tv.protection

data class ProtectionSnapshot(
    val tunnel: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val dns: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val backend: ProtectionState = ProtectionState.NOT_CONFIGURED,
    val detail: String? = null,
    val lastUpdatedMillis: Long? = null
)
