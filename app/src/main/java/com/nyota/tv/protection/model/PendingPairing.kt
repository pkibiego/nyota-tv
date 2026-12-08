package com.nyota.tv.protection.model

data class PendingPairing(
    val code: String,
    val pollToken: String,
    val privateKey: String,
    val displayName: String,
    val expiresAtMillis: Long
)
