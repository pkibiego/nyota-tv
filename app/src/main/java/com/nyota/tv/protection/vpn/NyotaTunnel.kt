package com.nyota.tv.protection.vpn

import com.wireguard.android.backend.Tunnel

class NyotaTunnel(
    private val onState: (Tunnel.State) -> Unit = {}
) : Tunnel {
    override fun getName(): String = "nyota"

    override fun onStateChange(newState: Tunnel.State) {
        onState(newState)
    }
}
