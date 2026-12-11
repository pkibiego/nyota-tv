package com.nyota.tv.protection

import com.nyota.tv.protection.model.PairingStatus

enum class ProtectionAction {
    NONE,
    PAIR,
    CANCEL_PAIRING,
    ALLOW_VPN,
    CONNECT,
    RETRY,
    RE_PAIR
}

enum class ProtectionTone { NEUTRAL, SUCCESS, WARNING, ERROR }

data class ProtectionSummary(
    val title: String,
    val detail: String,
    val action: ProtectionAction,
    val tone: ProtectionTone
)

object ProtectionSummaryPolicy {
    const val DNS_FRESH_MILLIS = 5 * 60 * 1000L
    const val BACKEND_FRESH_MILLIS = 3 * 60 * 1000L

    /**
     * True when DNS filtering is actually doing its job: tunnel up and the DNS probe
     * verified recently. The home screen uses this to stop advertising protection once
     * it is quietly working.
     */
    fun isDnsFilteringActive(
        snapshot: ProtectionSnapshot,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (snapshot.tunnel != ProtectionState.CONNECTED) return false
        if (snapshot.dns != ProtectionState.CONNECTED) return false
        val verified = snapshot.lastDnsVerifiedMillis ?: return false
        return now - verified <= DNS_FRESH_MILLIS
    }

    fun summarize(
        snapshot: ProtectionSnapshot,
        now: Long = System.currentTimeMillis()
    ): ProtectionSummary {
        val pairing = snapshot.pairing
        when (pairing.status) {
            PairingStatus.REQUESTING -> return ProtectionSummary(
                "Requesting a pairing code",
                "Contacting Nyota Control.",
                ProtectionAction.NONE,
                ProtectionTone.NEUTRAL
            )
            PairingStatus.WAITING_FOR_ADMIN -> return ProtectionSummary(
                "Waiting for an administrator",
                "Compare the code on this TV with the pending device in Nyota Admin.",
                ProtectionAction.CANCEL_PAIRING,
                ProtectionTone.NEUTRAL
            )
            PairingStatus.DENIED -> return ProtectionSummary(
                "Pairing was denied",
                "Ask the administrator to approve this TV, then try again.",
                ProtectionAction.PAIR,
                ProtectionTone.ERROR
            )
            PairingStatus.EXPIRED -> return ProtectionSummary(
                "Pairing code expired",
                "Generate a new code and approve it in Nyota Admin.",
                ProtectionAction.PAIR,
                ProtectionTone.WARNING
            )
            PairingStatus.ERROR -> if (snapshot.tunnel == ProtectionState.NOT_CONFIGURED) {
                return ProtectionSummary(
                    "Pairing needs attention",
                    pairing.detail ?: "Could not request a pairing code.",
                    ProtectionAction.PAIR,
                    ProtectionTone.ERROR
                )
            }
            else -> Unit
        }

        return when (snapshot.tunnel) {
            ProtectionState.REVOKED -> ProtectionSummary(
                "This TV is no longer authorised",
                "Re-pair this TV to restore protection.",
                ProtectionAction.RE_PAIR,
                ProtectionTone.ERROR
            )
            ProtectionState.NOT_CONFIGURED -> ProtectionSummary(
                "Protection has not been set up on this TV",
                "Pair with Nyota Control to enable DNS filtering.",
                ProtectionAction.PAIR,
                ProtectionTone.NEUTRAL
            )
            ProtectionState.PERMISSION_REQUIRED -> ProtectionSummary(
                "VPN permission is required",
                "Allow Nyota TV to create a VPN connection.",
                ProtectionAction.ALLOW_VPN,
                ProtectionTone.WARNING
            )
            ProtectionState.CONNECTING -> ProtectionSummary(
                "Connecting protection",
                "Starting the WireGuard tunnel.",
                ProtectionAction.NONE,
                ProtectionTone.NEUTRAL
            )
            ProtectionState.RECONNECTING -> ProtectionSummary(
                "Reconnecting protection",
                "Waiting for the network and tunnel to recover.",
                ProtectionAction.NONE,
                ProtectionTone.NEUTRAL
            )
            ProtectionState.DISCONNECTING -> ProtectionSummary(
                "Disconnecting protection",
                "Stopping the WireGuard tunnel.",
                ProtectionAction.NONE,
                ProtectionTone.NEUTRAL
            )
            ProtectionState.VPN_CONFLICT -> ProtectionSummary(
                "Another VPN is active",
                "Disable the other VPN, then try again.",
                ProtectionAction.RETRY,
                ProtectionTone.WARNING
            )
            ProtectionState.CONNECTED -> connectedSummary(snapshot, now)
            ProtectionState.DISCONNECTED -> ProtectionSummary(
                "Protection is not connected",
                "Connect to resume DNS filtering.",
                ProtectionAction.CONNECT,
                ProtectionTone.NEUTRAL
            )
            ProtectionState.ERROR -> ProtectionSummary(
                "Protection needs attention",
                snapshot.detail ?: "The tunnel could not be started.",
                ProtectionAction.RETRY,
                ProtectionTone.ERROR
            )
        }
    }

    private fun connectedSummary(
        snapshot: ProtectionSnapshot,
        now: Long
    ): ProtectionSummary {
        val dnsFresh = snapshot.dns == ProtectionState.CONNECTED &&
            snapshot.lastDnsVerifiedMillis?.let { now - it <= DNS_FRESH_MILLIS } == true
        if (!dnsFresh) {
            return ProtectionSummary(
                "VPN connected — DNS filtering needs attention",
                "The tunnel is up, but DNS filtering has not been verified recently.",
                ProtectionAction.RETRY,
                ProtectionTone.WARNING
            )
        }
        val backendFresh = snapshot.backend == ProtectionState.CONNECTED &&
            snapshot.lastBackendSuccessMillis?.let { now - it <= BACKEND_FRESH_MILLIS } == true
        return if (backendFresh) {
            ProtectionSummary(
                "DNS protection is active",
                "Only DNS requests use the VPS. Video and ordinary app traffic stay direct.",
                ProtectionAction.NONE,
                ProtectionTone.SUCCESS
            )
        } else {
            ProtectionSummary(
                "DNS protection is working",
                "Nyota Control is temporarily unavailable. Retry the control connection.",
                ProtectionAction.RETRY,
                ProtectionTone.WARNING
            )
        }
    }
}
