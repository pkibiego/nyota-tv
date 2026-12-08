package com.nyota.tv.protection.api

import com.nyota.tv.protection.model.TunnelConfig

interface NyotaApi {
    fun requestPairing(
        displayName: String,
        publicKey: String,
        appVersion: String,
        androidVersion: String
    ): PairingCreated

    fun pollPairing(code: String, pollToken: String): PairingPoll

    fun redeem(
        token: String,
        displayName: String,
        publicKey: String,
        appVersion: String,
        androidVersion: String
    ): EnrolmentResult

    fun fetchConfig(apiToken: String): TunnelConfig

    fun sendHeartbeat(apiToken: String, vpnState: String, dnsState: String): Int
}
