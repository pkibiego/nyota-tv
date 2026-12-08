package com.nyota.tv.protection

enum class ProtectionState(val label: String) {
    NOT_CONFIGURED("Not configured"),
    PERMISSION_REQUIRED("Permission required"),
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    RECONNECTING("Reconnecting"),
    DISCONNECTING("Disconnecting"),
    ERROR("Error"),
    VPN_CONFLICT("VPN conflict"),
    REVOKED("Revoked")
}
