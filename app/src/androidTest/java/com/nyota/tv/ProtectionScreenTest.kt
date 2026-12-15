package com.nyota.tv

import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nyota.tv.protection.ProtectionActions
import com.nyota.tv.protection.ProtectionMode
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.model.PairingSnapshot
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.ui.screens.ProtectionScreenView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtectionScreenTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun screen() = ProtectionScreenView(
        context,
        object : ProtectionActions {
            override fun pair() = Unit
            override fun cancelPairing() = Unit
            override fun allowVpn() = Unit
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun retry() = Unit
            override fun reset() = Unit
            override fun rePair() = Unit
            override fun backHome() = Unit
            override fun usePublicDns() = Unit
            override fun usePrivateProtection() = Unit
        }
    )

    @Test
    fun notConfiguredShowsPairButton() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = screen()
            view.bind(ProtectionSnapshot())
            assertEquals(
                "Not configured",
                view.findViewById<TextView>(R.id.protection_tunnel_status).text.toString()
            )
            assertTrue(view.findViewById<Button>(R.id.protection_setup_button).isEnabled)
        }
    }

    @Test
    fun waitingPairingShowsCode() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = screen()
            view.bind(
                ProtectionSnapshot(
                    pairing = PairingSnapshot(
                        code = "K7M4-P9Q2",
                        status = PairingStatus.WAITING_FOR_ADMIN
                    )
                )
            )
            assertEquals(
                "K7M4-P9Q2",
                view.findViewById<TextView>(R.id.protection_code_text).text.toString()
            )
            assertEquals(
                View.VISIBLE,
                view.findViewById<View>(R.id.protection_cancel_pairing).visibility
            )
        }
    }

    @Test
    fun connectedSnapshotNeverHidesDnsFailure() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = screen()
            view.bind(
                ProtectionSnapshot(
                    tunnel = ProtectionState.CONNECTED,
                    dns = ProtectionState.ERROR,
                    backend = ProtectionState.CONNECTED,
                    detail = "DNS check failed"
                )
            )
            assertEquals(
                "Connected",
                view.findViewById<TextView>(R.id.protection_tunnel_status).text.toString()
            )
            assertEquals(
                "Error",
                view.findViewById<TextView>(R.id.protection_dns_status).text.toString()
            )
            assertEquals(
                "DNS protection needs attention",
                view.findViewById<TextView>(R.id.protection_outcome).text.toString()
            )
            assertEquals(
                View.VISIBLE,
                view.findViewById<View>(R.id.protection_retry).visibility
            )
        }
    }

    @Test
    fun publicOffStateShowsOneTapConnectAndNoReset() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = screen()
            view.bind(
                ProtectionSnapshot(
                    mode = ProtectionMode.PUBLIC_ADGUARD,
                    tunnel = ProtectionState.DISCONNECTED,
                    dns = ProtectionState.DISCONNECTED
                )
            )
            assertEquals(
                "DNS protection is off",
                view.findViewById<TextView>(R.id.protection_outcome).text.toString()
            )
            assertEquals(
                "Off",
                view.findViewById<TextView>(R.id.protection_tunnel_status).text.toString()
            )
            assertEquals(
                "Not verified",
                view.findViewById<TextView>(R.id.protection_dns_status).text.toString()
            )
            assertEquals(
                "Public AdGuard DNS",
                view.findViewById<TextView>(R.id.protection_backend_status).text.toString()
            )
            val connect = view.findViewById<Button>(R.id.protection_connect)
            assertEquals(View.VISIBLE, connect.visibility)
            assertEquals("Turn on AdGuard DNS", connect.text.toString())
            assertEquals(View.GONE, view.findViewById<View>(R.id.protection_reset).visibility)
            assertEquals(
                View.VISIBLE,
                view.findViewById<View>(R.id.protection_use_private).visibility
            )
        }
    }

    @Test
    fun waitingPairingShowsCountdown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = screen()
            val expires = System.currentTimeMillis() + 9 * 60_000L + 40_000L
            view.bind(
                ProtectionSnapshot(
                    pairing = PairingSnapshot(
                        code = "K7M4-P9Q2",
                        status = PairingStatus.WAITING_FOR_ADMIN,
                        expiresAtMillis = expires
                    )
                )
            )
            val countdown = view.findViewById<TextView>(R.id.protection_pair_status).text.toString()
            assertTrue(countdown.startsWith("Code expires in "))
            assertEquals(View.VISIBLE, view.findViewById<View>(R.id.protection_cancel_pairing).visibility)
        }
    }
}
