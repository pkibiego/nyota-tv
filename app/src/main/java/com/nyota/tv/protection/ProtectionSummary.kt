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
     * True when DNS filtering is actually doing its job: tunnel/relay up and the DNS probe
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
        if (snapshot.mode == ProtectionMode.PUBLIC_ADGUARD) {
            return summarizePublic(snapshot, now)
        }
        return summarizePrivate(snapshot, now)
    }

    private fun summarizePublic(
        snapshot: ProtectionSnapshot,
        now: Long
    ): ProtectionSummary = when (snapshot.tunnel) {
        ProtectionState.NOT_CONFIGURED, ProtectionState.DISCONNECTED, ProtectionState.REVOKED ->
            ProtectionSummary(
                "DNS protection is off",
                "Turn on AdGuard DNS to block ads and trackers on this TV. No account needed.",
                ProtectionAction.CONNECT,
                ProtectionTone.NEUTRAL
            )
        ProtectionState.PERMISSION_REQUIRED -> ProtectionSummary(
            "VPN permission is required",
            "Allow Nyota TV to create a VPN connection for DNS filtering.",
            ProtectionAction.ALLOW_VPN,
            ProtectionTone.WARNING
        )
        ProtectionState.CONNECTING -> ProtectionSummary(
            "Connecting to AdGuard DNS",
            "Starting the DNS relay.",
            ProtectionAction.NONE,
            ProtectionTone.NEUTRAL
        )
        ProtectionState.RECONNECTING -> ProtectionSummary(
            "Reconnecting protection",
            "Waiting for the network and DNS relay to recover.",
            ProtectionAction.NONE,
            ProtectionTone.NEUTRAL
        )
        ProtectionState.DISCONNECTING -> ProtectionSummary(
            "Disconnecting protection",
            "Stopping the DNS relay.",
            ProtectionAction.NONE,
            ProtectionTone.NEUTRAL
        )
        ProtectionState.VPN_CONFLICT -> ProtectionSummary(
            "Another VPN is active",
            "Disable the other VPN, then try again.",
            ProtectionAction.RETRY,
            ProtectionTone.WARNING
        )
        ProtectionState.ERROR -> ProtectionSummary(
            "DNS protection needs attention",
            snapshot.detail ?: "The DNS relay couldn't be started.",
            ProtectionAction.RETRY,
            ProtectionTone.ERROR
        )
        ProtectionState.CONNECTED -> connectedPublic(snapshot, now)
    }

    private fun connectedPublic(
        snapshot: ProtectionSnapshot,
        now: Long
    ): ProtectionSummary {
        val dnsFresh = snapshot.dns == ProtectionState.CONNECTED &&
            snapshot.lastDnsVerifiedMillis?.let { now - it <= DNS_FRESH_MILLIS } == true
        return if (dnsFresh) {
            ProtectionSummary(
                "AdGuard DNS protection is active",
                "Only DNS lookups go to AdGuard DNS. Video and other traffic stay direct.",
                ProtectionAction.NONE,
                ProtectionTone.SUCCESS
            )
        } else {
            ProtectionSummary(
                "DNS protection needs attention",
                "The relay is running, but DNS has not been verified recently.",
                ProtectionAction.RETRY,
                ProtectionTone.WARNING
            )
        }
    }

    private fun summarizePrivate(
        snapshot: ProtectionSnapshot,
        now: Long
    ): ProtectionSummary {
        val pairing = snapshot.pairing
        when (pairing.status) {
            PairingStatus.REQUESTING -> return ProtectionSummary(
                "Requesting a setup code",
                "Contacting the protection server.",
                ProtectionAction.NONE,
                ProtectionTone.NEUTRAL
            )
            PairingStatus.WAITING_FOR_ADMIN -> return ProtectionSummary(
                "Waiting for an administrator",
                "Ask an administrator to approve this TV.",
                ProtectionAction.CANCEL_PAIRING,
                ProtectionTone.NEUTRAL
            )
            PairingStatus.DENIED -> return ProtectionSummary(
                "Setup was denied",
                "Ask the administrator to approve this TV, then try again.",
                ProtectionAction.PAIR,
                ProtectionTone.ERROR
            )
            PairingStatus.EXPIRED -> return ProtectionSummary(
                "Setup code expired",
                "Generate a new code and ask an administrator to approve it.",
                ProtectionAction.PAIR,
                ProtectionTone.WARNING
            )
            PairingStatus.ERROR -> if (snapshot.tunnel == ProtectionState.NOT_CONFIGURED) {
                return ProtectionSummary(
                    "Setup needs attention",
                    pairing.detail ?: "Couldn't request a setup code.",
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
                "Protection isn't set up on this TV",
                "Pair with a protection server to turn on DNS filtering.",
                ProtectionAction.PAIR,
                ProtectionTone.NEUTRAL
            )
            ProtectionState.PERMISSION_REQUIRED -> ProtectionSummary(
                "VPN permission is required",
                "Allow Nyota TV to create a VPN connection for DNS filtering.",
                ProtectionAction.ALLOW_VPN,
                ProtectionTone.WARNING
            )
            ProtectionState.CONNECTING -> ProtectionSummary(
                "Connecting protection",
                "Starting the DNS tunnel.",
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
                "Stopping the DNS tunnel.",
                ProtectionAction.NONE,
                ProtectionTone.NEUTRAL
            )
            ProtectionState.VPN_CONFLICT -> ProtectionSummary(
                "Another VPN is active",
                "Disable the other VPN, then try again.",
                ProtectionAction.RETRY,
                ProtectionTone.WARNING
            )
            ProtectionState.CONNECTED -> connectedPrivate(snapshot, now)
            ProtectionState.DISCONNECTED -> ProtectionSummary(
                "Protection is off",
                "Connect to resume DNS filtering.",
                ProtectionAction.CONNECT,
                ProtectionTone.NEUTRAL
            )
            ProtectionState.ERROR -> ProtectionSummary(
                "Protection needs attention",
                snapshot.detail ?: "The protection tunnel couldn't be started.",
                ProtectionAction.RETRY,
                ProtectionTone.ERROR
            )
        }
    }

    private fun connectedPrivate(
        snapshot: ProtectionSnapshot,
        now: Long
    ): ProtectionSummary {
        val dnsFresh = snapshot.dns == ProtectionState.CONNECTED &&
            snapshot.lastDnsVerifiedMillis?.let { now - it <= DNS_FRESH_MILLIS } == true
        if (!dnsFresh) {
            return ProtectionSummary(
                "DNS protection needs attention",
                "The tunnel is up, but DNS filtering hasn't been verified recently.",
                ProtectionAction.RETRY,
                ProtectionTone.WARNING
            )
        }
        val backendFresh = snapshot.backend == ProtectionState.CONNECTED &&
            snapshot.lastBackendSuccessMillis?.let { now - it <= BACKEND_FRESH_MILLIS } == true
        return if (backendFresh) {
            ProtectionSummary(
                "DNS protection is active",
                "Only DNS lookups go through the protection server. Video and other traffic stay direct.",
                ProtectionAction.NONE,
                ProtectionTone.SUCCESS
            )
        } else {
            ProtectionSummary(
                "DNS protection is working",
                "The protection server is temporarily unavailable. Retry the control connection.",
                ProtectionAction.RETRY,
                ProtectionTone.WARNING
            )
        }
    }
}
