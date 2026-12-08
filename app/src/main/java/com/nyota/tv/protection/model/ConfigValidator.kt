package com.nyota.tv.protection.model

import java.net.InetAddress

private val KEY = Regex("^[A-Za-z0-9+/]{43}=$")

object ConfigValidator {

    fun validate(config: TunnelConfig): String? {
        if (!KEY.matches(config.serverPublicKey)) return "Invalid server key"
        if (config.persistentKeepalive !in 0..65535) return "Invalid keepalive"
        val address = parseV4Cidr(config.address) ?: return "Invalid tunnel address"
        if (address.second != 32) return "Tunnel address must be /32"

        val allowed = parseV4Cidr(config.allowedIps) ?: return "Invalid allowed IPs"
        if (allowed.second != 32) return "Allowed IPs must be a single /32"
        if (allowed.first != config.dns) return "DNS must be inside the allowed route"

        val dns = runCatching { InetAddress.getByName(config.dns) }.getOrNull()
            ?: return "Invalid DNS address"
        if (dns.address.size != 4) return "DNS must be IPv4"

        val host = config.endpoint.substringBeforeLast(':', "")
        val port = config.endpoint.substringAfterLast(':', "").toIntOrNull()
        if (host.isBlank() || port !in 1..65535) return "Invalid endpoint"
        return null
    }

    private fun parseV4Cidr(value: String): Pair<String, Int>? {
        val parts = value.split("/")
        if (parts.size != 2) return null
        val prefix = parts[1].toIntOrNull() ?: return null
        if (prefix !in 0..32) return null
        val address = runCatching { InetAddress.getByName(parts[0]) }.getOrNull() ?: return null
        if (address.address.size != 4) return null
        return parts[0] to prefix
    }
}
