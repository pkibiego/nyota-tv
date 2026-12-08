package com.nyota.tv.protection.model

data class TunnelConfig(
    val serverPublicKey: String,
    val endpoint: String,
    val address: String,
    val dns: String,
    val allowedIps: String,
    val persistentKeepalive: Int,
    val configVersion: Int,
    val policy: String
)
