package com.nyota.tv.protection.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the notification "Disconnect" action, which used to leave the
 * foreground service, its notification and the 60 s heartbeat running after the tunnel was
 * torn down because scheduleHeartbeat() cancelled the pending stopSelf().
 */
class ServiceActionsTest {

    @Test
    fun disconnectNeitherArmsTheHeartbeatNorAsksForARestart() {
        assertFalse(ServiceActions.schedulesHeartbeat(ServiceActions.DISCONNECT))
        assertFalse(ServiceActions.requestsStickyRestart(ServiceActions.DISCONNECT))
        assertTrue(ServiceActions.stopsService(ServiceActions.DISCONNECT))
    }

    @Test
    fun everyOtherActionKeepsTheServiceAndItsHeartbeat() {
        listOf(
            ServiceActions.CONNECT,
            ServiceActions.RECONNECT,
            ServiceActions.SYNC,
            null
        ).forEach { action ->
            assertTrue(
                "action $action must arm the heartbeat",
                ServiceActions.schedulesHeartbeat(action)
            )
            assertTrue(
                "action $action must keep the sticky restart",
                ServiceActions.requestsStickyRestart(action)
            )
            assertFalse("action $action must not stop the service", ServiceActions.stopsService(action))
        }
    }
}
