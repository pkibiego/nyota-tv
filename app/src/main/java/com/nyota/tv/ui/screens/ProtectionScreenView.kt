package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionActions
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.ui.LauncherSectionView

class ProtectionScreenView(
    context: Context,
    private val actions: ProtectionActions
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tunnelStatus = statusValue(R.id.protection_tunnel_status)
    private val dnsStatus = statusValue(R.id.protection_dns_status)
    private val backendStatus = statusValue(R.id.protection_backend_status)
    private val detail = TextView(context).apply {
        id = R.id.protection_detail
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }
    private val code = TextView(context).apply {
        id = R.id.protection_code_text
        textSize = 28f
        typeface = Typeface.MONOSPACE
        setTextColor(context.getColor(R.color.nyota_accent))
        gravity = Gravity.CENTER_HORIZONTAL
    }
    private val pairStatus = TextView(context).apply {
        id = R.id.protection_pair_status
        textSize = 14f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }
    private val pairButton = button(R.id.protection_setup_button, "Pair this TV") { actions.pair() }
    private val cancelPair = button(R.id.protection_cancel_pairing, "Cancel") { actions.cancelPairing() }
    private val allowVpn = button(R.id.protection_allow_vpn, "Allow VPN") { actions.allowVpn() }
    private val connect = button(R.id.protection_connect, "Connect") { actions.connect() }
    private val disconnect = button(R.id.protection_disconnect, "Disconnect") { actions.disconnect() }
    private val retry = button(R.id.protection_retry, "Retry") { actions.retry() }
    private val reset = button(R.id.protection_reset, "Reset protection") { actions.reset() }
    private val back = button(R.id.protection_back_home, "Back to Home") { actions.backHome() }

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.addView(title("Protection", 30f), matchWrap(top = dp(4)))
        content.addView(
            body("DNS filtering through Nyota Control over a WireGuard tunnel."),
            matchWrap(top = dp(8))
        )
        content.addView(statusRow("VPN tunnel", tunnelStatus), matchWrap(top = dp(18)))
        content.addView(statusRow("DNS filtering", dnsStatus), matchWrap(top = dp(8)))
        content.addView(statusRow("Nyota Control backend", backendStatus), matchWrap(top = dp(8)))
        content.addView(detail, matchWrap(top = dp(10)))
        content.addView(pairButton, wrapWrap(top = dp(18)))
        content.addView(code, matchWrap(top = dp(12)))
        content.addView(pairStatus, matchWrap(top = dp(4)))
        content.addView(cancelPair, wrapWrap(top = dp(8)))
        content.addView(allowVpn, wrapWrap(top = dp(8)))
        content.addView(connect, wrapWrap(top = dp(8)))
        content.addView(disconnect, wrapWrap(top = dp(8)))
        content.addView(retry, wrapWrap(top = dp(8)))
        content.addView(reset, wrapWrap(top = dp(8)))

        content.addView(heading("What DNS-only protection means"), matchWrap(top = dp(22)))
        content.addView(
            bullet("Only DNS requests travel through the VPS. Video and ordinary app traffic stay direct."),
            matchWrap(top = dp(6))
        )
        content.addView(
            bullet("This is not a full VPN and does not hide your IP address or location."),
            matchWrap()
        )
        content.addView(
            bullet("Private DNS and app-level DoH/DoT may bypass filtering."),
            matchWrap()
        )
        content.addView(back, wrapWrap(top = dp(22)))
    }

    fun bind(snapshot: ProtectionSnapshot) {
        tunnelStatus.text = snapshot.tunnel.label
        dnsStatus.text = snapshot.dns.label
        backendStatus.text = snapshot.backend.label
        detail.text = snapshot.detail.orEmpty()
        detail.visibility = if (snapshot.detail == null) View.GONE else View.VISIBLE

        val pairing = snapshot.pairing
        val waiting = pairing.status == PairingStatus.WAITING_FOR_ADMIN
        code.text = pairing.code.orEmpty()
        code.visibility = if (waiting) View.VISIBLE else View.GONE
        pairStatus.text = when (pairing.status) {
            PairingStatus.REQUESTING -> "Requesting a code…"
            PairingStatus.WAITING_FOR_ADMIN -> "Waiting for an administrator"
            PairingStatus.DENIED -> "Pairing was denied"
            PairingStatus.EXPIRED -> "Pairing expired"
            PairingStatus.ERROR -> pairing.detail ?: "Pairing failed"
            else -> ""
        }
        pairStatus.visibility = if (pairStatus.text.isBlank()) View.GONE else View.VISIBLE
        cancelPair.visibility = if (waiting) View.VISIBLE else View.GONE

        pairButton.isEnabled = snapshot.tunnel == ProtectionState.NOT_CONFIGURED &&
            pairing.status == PairingStatus.IDLE
        val configured = snapshot.tunnel != ProtectionState.NOT_CONFIGURED ||
            snapshot.backend != ProtectionState.NOT_CONFIGURED
        allowVpn.visibility =
            if (snapshot.tunnel == ProtectionState.PERMISSION_REQUIRED) View.VISIBLE else View.GONE
        connect.visibility = if (configured && snapshot.tunnel in setOf(
                ProtectionState.DISCONNECTED,
                ProtectionState.ERROR,
                ProtectionState.REVOKED
            )
        ) View.VISIBLE else View.GONE
        disconnect.visibility = if (snapshot.tunnel in setOf(
                ProtectionState.CONNECTING,
                ProtectionState.CONNECTED,
                ProtectionState.RECONNECTING
            )
        ) View.VISIBLE else View.GONE
        retry.visibility = if (snapshot.tunnel == ProtectionState.ERROR ||
            snapshot.tunnel == ProtectionState.VPN_CONFLICT
        ) View.VISIBLE else View.GONE
        reset.visibility = if (snapshot.tunnel == ProtectionState.REVOKED ||
            snapshot.tunnel == ProtectionState.ERROR
        ) View.VISIBLE else View.GONE
    }

    override val root: View get() = this

    override fun focusFirst() {
        when {
            pairButton.isEnabled -> pairButton.requestFocus()
            allowVpn.visibility == View.VISIBLE -> allowVpn.requestFocus()
            connect.visibility == View.VISIBLE -> connect.requestFocus()
            else -> back.requestFocus()
        }
    }

    private fun button(id: Int, label: String, action: () -> Unit) = Button(context).apply {
        this.id = id
        text = label
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun statusRow(label: String, value: TextView): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(context.getColor(R.color.nyota_surface))
                setStroke(dp(1), context.getColor(R.color.nyota_surface_elevated))
            }
            addView(TextView(context).apply {
                text = label
                textSize = 15f
                setTextColor(context.getColor(R.color.nyota_text_primary))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(value)
        }

    private fun statusValue(id: Int): TextView = TextView(context).apply {
        this.id = id
        text = "Not configured"
        textSize = 14f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
        gravity = Gravity.END
    }

    private fun title(text: String, size: Float): TextView = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun heading(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 18f
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun body(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }

    private fun bullet(text: String): TextView = body("•  $text")

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun wrapWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
