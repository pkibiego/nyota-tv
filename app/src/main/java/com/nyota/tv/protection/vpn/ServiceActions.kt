package com.nyota.tv.protection.vpn

/**
 * Pure decision helpers for [ProtectionService] start intents.
 *
 * They are kept free of Android types so the behaviour can be unit tested on the JVM. The
 * action strings live here and the service's companion constants delegate to them, so there
 * is exactly one definition of each.
 */
object ServiceActions {
    const val CONNECT = "com.nyota.tv.protection.CONNECT"
    const val DISCONNECT = "com.nyota.tv.protection.DISCONNECT"
    const val RECONNECT = "com.nyota.tv.protection.RECONNECT"
    const val SYNC = "com.nyota.tv.protection.SYNC"

    fun stopsService(action: String?): Boolean = action == DISCONNECT

    /**
     * A disconnect must never arm the heartbeat: the heartbeat runnable keeps the handler
     * busy and used to cancel the pending stopSelf(), leaving a foreground service with a
     * notification and a 60 s poll running after the tunnel was already torn down.
     */
    fun schedulesHeartbeat(action: String?): Boolean = !stopsService(action)

    /** A disconnect must not ask the system to restart the service afterwards. */
    fun requestsStickyRestart(action: String?): Boolean = !stopsService(action)
}
