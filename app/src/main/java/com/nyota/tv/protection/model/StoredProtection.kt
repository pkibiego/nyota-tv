package com.nyota.tv.protection.model

data class StoredProtection(
    val apiToken: String,
    val privateKey: String,
    val config: TunnelConfig,
    val autoConnect: Boolean
)
