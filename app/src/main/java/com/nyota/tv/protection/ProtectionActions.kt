package com.nyota.tv.protection

interface ProtectionActions {
    fun pair()
    fun cancelPairing()
    fun allowVpn()
    fun connect()
    fun disconnect()
    fun retry()
    fun reset()
    fun rePair()
    fun backHome()
    fun usePublicDns()
    fun usePrivateProtection()
}
