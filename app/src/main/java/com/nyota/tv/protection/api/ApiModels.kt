package com.nyota.tv.protection.api

import com.nyota.tv.protection.model.TunnelConfig

data class PairingCreated(
    val code: String,
    val pollToken: String,
    val expiresAtMillis: Long
)

sealed class PairingPoll {
    data class Pending(val expiresAtMillis: Long) : PairingPoll()
    data class Approved(val token: String, val expiresAtMillis: Long) : PairingPoll()
    data object Delivered : PairingPoll()
    data object Denied : PairingPoll()
    data object Expired : PairingPoll()
}

data class EnrolmentResult(val apiToken: String, val config: TunnelConfig)

sealed class ApiException(message: String) : Exception(message) {
    class Unauthorized : ApiException("Unauthorized")
    class NotFound : ApiException("Not found")
    class Conflict : ApiException("Conflict")
    class RateLimited : ApiException("Rate limited")
    class ServerError : ApiException("Server error")
    class NetworkError : ApiException("Network error")
    class MalformedResponse : ApiException("Malformed response")
}
