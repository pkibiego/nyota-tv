package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.provider.Settings
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionAction
import com.nyota.tv.protection.ProtectionActions
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.diagnostics.PrivateDns
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.ProtectionSummaryPolicy
import com.nyota.tv.protection.ProtectionTone
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.ui.LauncherSectionView

class ProtectionScreenView(
    context: Context,
    private val actions: ProtectionActions
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val outcome = TextView(context).apply {
        id = R.id.protection_outcome
        textSize = 26f
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val outcomeDetail = TextView(context).apply {
        id = R.id.protection_outcome_detail
        textSize = 15f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }
    private val outcomeCard = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(18), dp(20), dp(18))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(context.getColor(R.color.nyota_surface))
            setStroke(dp(1), context.getColor(R.color.nyota_surface_elevated))
        }
        addView(outcome)
        addView(outcomeDetail, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
    }
    private val tunnelStatus = statusValue(R.id.protection_tunnel_status)
    private val dnsStatus = statusValue(R.id.protection_dns_status)
    private val backendStatus = statusValue(R.id.protection_backend_status)
    private val privateDnsWarning = TextView(context).apply {
        id = R.id.protection_private_dns
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_warning))
        visibility = View.GONE
    }
    private val failOpenWarning = TextView(context).apply {
        id = R.id.protection_fail_open
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_warning))
        visibility = View.GONE
    }
    private val identity = TextView(context).apply {
        id = R.id.protection_identity
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_text_muted))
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
    private var currentAction: ProtectionAction = ProtectionAction.NONE

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.addView(title("Protection Centre", 30f), matchWrap(top = dp(4)))
        content.addView(outcomeCard, matchWrap(top = dp(12)))

        content.addView(pairButton, wrapWrap(top = dp(14)))
        content.addView(code, matchWrap(top = dp(12)))
        content.addView(pairStatus, matchWrap(top = dp(4)))
        content.addView(cancelPair, wrapWrap(top = dp(8)))
        content.addView(allowVpn, wrapWrap(top = dp(8)))
        content.addView(connect, wrapWrap(top = dp(8)))
        content.addView(retry, wrapWrap(top = dp(8)))
        content.addView(disconnect, wrapWrap(top = dp(8)))

        content.addView(statusRow("VPN tunnel", tunnelStatus), matchWrap(top = dp(18)))
        content.addView(statusRow("DNS filtering", dnsStatus), matchWrap(top = dp(8)))
        content.addView(statusRow("Nyota Control", backendStatus), matchWrap(top = dp(8)))
        content.addView(privateDnsWarning, matchWrap(top = dp(10)))
        content.addView(failOpenWarning, matchWrap(top = dp(6)))
        content.addView(identity, matchWrap(top = dp(10)))

        content.addView(heading("More actions"), matchWrap(top = dp(20)))
        content.addView(reset, wrapWrap(top = dp(6)))
        content.addView(back, wrapWrap(top = dp(8)))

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
    }

    fun bind(snapshot: ProtectionSnapshot) {
        val summary = ProtectionSummaryPolicy.summarize(snapshot)
        currentAction = summary.action
        outcome.text = summary.title
        outcomeDetail.text = summary.detail
        val toneColour = when (summary.tone) {
            ProtectionTone.SUCCESS -> R.color.nyota_success
            ProtectionTone.WARNING -> R.color.nyota_warning
            ProtectionTone.ERROR -> R.color.nyota_error
            ProtectionTone.NEUTRAL -> R.color.nyota_text_primary
        }
        outcome.setTextColor(context.getColor(toneColour))
        outcomeCard.contentDescription = "${summary.title}. ${summary.detail}"

        tunnelStatus.text = snapshot.tunnel.label
        dnsStatus.text = snapshot.dns.label
        backendStatus.text = snapshot.backend.label
        identity.text = listOfNotNull(
            snapshot.assignedAddress?.let { "Address $it" },
            snapshot.policy?.let { "Policy $it" }
        ).joinToString(" · ").ifBlank { "No protection identity yet" }

        val privateDns = PrivateDns.warning(
            Settings.Global.getString(context.contentResolver, "private_dns_mode"),
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        )
        privateDnsWarning.text = privateDns.orEmpty()
        privateDnsWarning.visibility = if (privateDns == null) View.GONE else View.VISIBLE

        // Fail-open: with autoConnect armed but the tunnel down, lookups go to the ISP
        // unfiltered. Say so rather than leaving a green-looking screen.
        val configured = snapshot.tunnel != ProtectionState.NOT_CONFIGURED
        val failOpen = configured && snapshot.tunnel != ProtectionState.CONNECTED
        if (failOpen) {
            failOpenWarning.text =
                "DNS is not being filtered: while the tunnel is down, lookups go to your ISP."
        }
        failOpenWarning.visibility = if (failOpen) View.VISIBLE else View.GONE

        val pairing = snapshot.pairing
        val waiting = pairing.status == PairingStatus.WAITING_FOR_ADMIN
        code.text = pairing.code.orEmpty()
        code.visibility = if (waiting) View.VISIBLE else View.GONE
        pairStatus.text = when (pairing.status) {
            PairingStatus.WAITING_FOR_ADMIN -> "Waiting for an administrator"
            else -> ""
        }
        pairStatus.visibility = if (pairStatus.text.isBlank()) View.GONE else View.VISIBLE
        cancelPair.visibility =
            if (summary.action == ProtectionAction.CANCEL_PAIRING) View.VISIBLE else View.GONE

        pairButton.visibility =
            if (summary.action == ProtectionAction.PAIR ||
                summary.action == ProtectionAction.RE_PAIR
            ) View.VISIBLE else View.GONE
        pairButton.text = when (summary.action) {
            ProtectionAction.RE_PAIR -> "Re-pair this TV"
            else -> when (pairing.status) {
                PairingStatus.DENIED -> "Try again"
                PairingStatus.EXPIRED -> "Generate a new code"
                PairingStatus.ERROR -> "Retry pairing"
                else -> "Pair this TV"
            }
        }
        pairButton.setOnClickListener {
            when (currentAction) {
                ProtectionAction.RE_PAIR -> actions.rePair()
                ProtectionAction.PAIR -> actions.pair()
                else -> Unit
            }
        }

        allowVpn.visibility =
            if (summary.action == ProtectionAction.ALLOW_VPN) View.VISIBLE else View.GONE
        connect.visibility =
            if (summary.action == ProtectionAction.CONNECT) View.VISIBLE else View.GONE
        retry.visibility =
            if (summary.action == ProtectionAction.RETRY) View.VISIBLE else View.GONE
        disconnect.visibility = if (snapshot.tunnel in setOf(
                ProtectionState.CONNECTED,
                ProtectionState.RECONNECTING
            )
        ) View.VISIBLE else View.GONE
        reset.visibility = if (snapshot.tunnel in setOf(
                ProtectionState.NOT_CONFIGURED,
                ProtectionState.REVOKED
            )
        ) View.GONE else View.VISIBLE
    }

    override val root: View get() = this

    override fun focusFirst() {
        when {
            pairButton.visibility == View.VISIBLE -> pairButton.requestFocus()
            allowVpn.visibility == View.VISIBLE -> allowVpn.requestFocus()
            connect.visibility == View.VISIBLE -> connect.requestFocus()
            retry.visibility == View.VISIBLE -> retry.requestFocus()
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

    private fun bullet(text: String): TextView = TextView(context).apply {
        this.text = "•  $text"
        textSize = 14f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }

    private fun body(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }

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
