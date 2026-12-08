package com.nyota.tv.protection.diagnostics

import com.nyota.tv.protection.ProtectionSnapshot

object ProtectionDiagnostics {
    fun lines(snapshot: ProtectionSnapshot): List<String> = listOfNotNull(
        "Tunnel: ${snapshot.tunnel.label}",
        "DNS: ${snapshot.dns.label}",
        "Backend: ${snapshot.backend.label}",
        snapshot.assignedAddress?.let { "Address: $it" },
        snapshot.endpoint?.let { "Endpoint: $it" },
        snapshot.policy?.let { "Policy: $it" },
        snapshot.configVersion?.let { "Config version: $it" }
    )
}
