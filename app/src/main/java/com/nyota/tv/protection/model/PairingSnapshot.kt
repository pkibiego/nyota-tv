package com.nyota.tv.protection.model

enum class PairingStatus {
    IDLE, REQUESTING, WAITING_FOR_ADMIN, APPROVED, DENIED, EXPIRED, ERROR
}

data class PairingSnapshot(
    val code: String? = null,
    val status: PairingStatus = PairingStatus.IDLE,
    val expiresAtMillis: Long? = null,
    val detail: String? = null
)
