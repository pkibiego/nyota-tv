package com.nyota.tv.ui.screens

import android.app.Activity
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.protection.PairingCountdown
import com.nyota.tv.protection.ProtectionAction
import com.nyota.tv.protection.ProtectionActions
import com.nyota.tv.protection.ProtectionMode
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.ProtectionSummaryPolicy
import com.nyota.tv.protection.ProtectionTone
import com.nyota.tv.protection.diagnostics.PrivateDns
import com.nyota.tv.protection.model.PairingStatus
import com.nyota.tv.ui.LauncherSectionView
import com.nyota.tv.ui.kit.NyotaButton
import com.nyota.tv.ui.kit.NyotaDialog
import com.nyota.tv.ui.kit.NyotaProgressStar
import com.nyota.tv.ui.kit.NyotaSectionHeader
import com.nyota.tv.ui.kit.NyotaTheme
import com.nyota.tv.ui.kit.nyotaCard

class ProtectionScreenView(
    context: Context,
    private val actions: ProtectionActions
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(48), 0, dp(48), 0)
    }
    private val progressStar = NyotaProgressStar(context).apply {
        id = R.id.protection_progress
    }
    private val outcome = TextView(context).apply {
        id = R.id.protection_outcome
        NyotaTheme.styleText(this, NyotaTheme.Type.OUTCOME, R.color.nyota_text_primary)
        includeFontPadding = false
    }
    private val outcomeDetail = TextView(context).apply {
        id = R.id.protection_outcome_detail
        NyotaTheme.styleText(this, NyotaTheme.Type.BODY, R.color.nyota_text_secondary)
    }
    private val outcomeCard = nyotaCard(context).apply {
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(outcome, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        titleRow.addView(progressStar, LinearLayout.LayoutParams(
            NyotaTheme.dp(context, 40),
            NyotaTheme.dp(context, 40)
        ).apply { leftMargin = NyotaTheme.dp(context, 12) })
        addView(titleRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        addView(outcomeDetail, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = NyotaTheme.dp(context, 6) })
    }

    private val tunnelLabel = statusLabel(context.getString(R.string.protection_label_vpn_tunnel))
    private val dnsLabel = statusLabel(context.getString(R.string.protection_label_dns_filtering))
    private val backendLabel = statusLabel(context.getString(R.string.protection_label_protection_server))
    private val tunnelStatus = statusValue(R.id.protection_tunnel_status)
    private val dnsStatus = statusValue(R.id.protection_dns_status)
    private val backendStatus = statusValue(R.id.protection_backend_status)

    private val privateDnsWarning = TextView(context).apply {
        id = R.id.protection_private_dns
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_warning)
        visibility = View.GONE
    }
    private val failOpenWarning = TextView(context).apply {
        id = R.id.protection_fail_open
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_warning)
        visibility = View.GONE
    }
    private val identity = TextView(context).apply {
        id = R.id.protection_identity
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_muted)
    }
    private val code = TextView(context).apply {
        id = R.id.protection_code_text
        NyotaTheme.styleText(this, NyotaTheme.Type.CODE, R.color.nyota_accent)
        gravity = Gravity.CENTER_HORIZONTAL
    }
    private val pairStatus = TextView(context).apply {
        id = R.id.protection_pair_status
        NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_secondary)
    }
    private val pairButton = NyotaButton(
        context,
        NyotaButton.Variant.PRIMARY,
        context.getString(R.string.protection_pair_button)
    ).apply {
        id = R.id.protection_setup_button
        setOnClickListener { actions.pair() }
    }
    private val cancelPair = NyotaButton(
        context,
        NyotaButton.Variant.GHOST,
        context.getString(R.string.cancel)
    ).apply {
        id = R.id.protection_cancel_pairing
        setOnClickListener { actions.cancelPairing() }
    }
    private val allowVpn = NyotaButton(
        context,
        NyotaButton.Variant.PRIMARY,
        context.getString(R.string.protection_allow_vpn)
    ).apply {
        id = R.id.protection_allow_vpn
        setOnClickListener { actions.allowVpn() }
    }
    private val connect = NyotaButton(
        context,
        NyotaButton.Variant.PRIMARY,
        context.getString(R.string.protection_connect)
    ).apply {
        id = R.id.protection_connect
        setOnClickListener { actions.connect() }
    }
    private val disconnect = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        context.getString(R.string.protection_disconnect)
    ).apply {
        id = R.id.protection_disconnect
        setOnClickListener { actions.disconnect() }
    }
    private val retry = NyotaButton(
        context,
        NyotaButton.Variant.PRIMARY,
        context.getString(R.string.protection_retry)
    ).apply {
        id = R.id.protection_retry
        setOnClickListener { actions.retry() }
    }
    private val reset = NyotaButton(
        context,
        NyotaButton.Variant.DESTRUCTIVE,
        context.getString(R.string.protection_reset)
    ).apply {
        id = R.id.protection_reset
        setOnClickListener {
            val activity = context as? Activity
            if (activity == null) {
                actions.reset()
            } else {
                NyotaDialog.confirm(
                    activity,
                    title = context.getString(R.string.protection_reset_title),
                    message = context.getString(R.string.protection_reset_message),
                    confirmLabel = context.getString(R.string.protection_reset),
                    destructive = true
                ) { actions.reset() }
            }
        }
    }
    private val back = NyotaButton(
        context,
        NyotaButton.Variant.GHOST,
        context.getString(R.string.protection_back_home)
    ).apply {
        id = R.id.protection_back_home
        setOnClickListener { actions.backHome() }
    }
    private val usePublicButton = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        context.getString(R.string.protection_use_public)
    ).apply {
        id = R.id.protection_use_public
        setOnClickListener { actions.usePublicDns() }
    }
    private val usePrivateButton = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        context.getString(R.string.protection_use_private)
    ).apply {
        id = R.id.protection_use_private
        setOnClickListener { actions.usePrivateProtection() }
    }

    private var currentAction: ProtectionAction = ProtectionAction.NONE
    private var currentMode: ProtectionMode = ProtectionMode.NYOTA_PRIVATE
    private var lastBoundMode: ProtectionMode? = null
    private var pairingExpiresAt: Long? = null
    private val countdownHandler = Handler(Looper.getMainLooper())
    private val countdownTick = object : Runnable {
        override fun run() {
            val text = PairingCountdown.remaining(
                pairingExpiresAt,
                System.currentTimeMillis()
            )
            pairStatus.text = text.orEmpty()
            pairStatus.visibility = if (text == null) View.GONE else View.VISIBLE
            if (text != null && pairingExpiresAt != null &&
                System.currentTimeMillis() < pairingExpiresAt!!
            ) {
                countdownHandler.postDelayed(this, 1_000)
            }
        }
    }

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.addView(title(context.getString(R.string.protection_title)), matchWrap())
        content.addView(outcomeCard, matchWrap(top = dp(12)))

        content.addView(pairButton, wrapWrap(top = dp(14)))
        content.addView(code, matchWrap(top = dp(12)))
        content.addView(pairStatus, matchWrap(top = dp(4)))
        content.addView(cancelPair, wrapWrap(top = dp(8)))
        content.addView(allowVpn, wrapWrap(top = dp(8)))
        content.addView(connect, wrapWrap(top = dp(8)))
        content.addView(retry, wrapWrap(top = dp(8)))
        content.addView(disconnect, wrapWrap(top = dp(8)))

        content.addView(statusRow(tunnelLabel, tunnelStatus), matchWrap(top = dp(18)))
        content.addView(statusRow(dnsLabel, dnsStatus), matchWrap(top = dp(8)))
        content.addView(statusRow(backendLabel, backendStatus), matchWrap(top = dp(8)))
        content.addView(privateDnsWarning, matchWrap(top = dp(10)))
        content.addView(failOpenWarning, matchWrap(top = dp(6)))
        content.addView(identity, matchWrap(top = dp(10)))

        content.addView(
            NyotaSectionHeader(context, context.getString(R.string.protection_more_actions)),
            matchWrap(top = dp(20))
        )
        content.addView(reset, wrapWrap(top = dp(8)))
        content.addView(usePublicButton, wrapWrap(top = dp(8)))
        content.addView(usePrivateButton, wrapWrap(top = dp(8)))
        content.addView(back, wrapWrap(top = dp(8)))

        content.addView(
            NyotaSectionHeader(context, context.getString(R.string.protection_what_dns_only_means)),
            matchWrap(top = dp(22))
        )
        content.addView(
            bullet(context.getString(R.string.protection_bullet_dns_only)),
            matchWrap(top = dp(6))
        )
        content.addView(
            bullet(context.getString(R.string.protection_bullet_not_vpn)),
            matchWrap()
        )
        content.addView(
            bullet(context.getString(R.string.protection_bullet_private_dns)),
            matchWrap()
        )
    }

    fun bind(snapshot: ProtectionSnapshot) {
        currentMode = snapshot.mode
        if (lastBoundMode != null && lastBoundMode != snapshot.mode) {
            post { scrollTo(0, 0) }
        }
        lastBoundMode = snapshot.mode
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
        outcome.setTextColor(NyotaTheme.color(context, toneColour))
        outcomeCard.contentDescription = context.getString(
            R.string.protection_outcome_description,
            summary.title,
            summary.detail
        )

        val publicMode = snapshot.mode == ProtectionMode.PUBLIC_ADGUARD
        val waitingState = summary.action == ProtectionAction.NONE &&
            (snapshot.pairing.status == PairingStatus.REQUESTING ||
                snapshot.tunnel == ProtectionState.CONNECTING ||
                snapshot.tunnel == ProtectionState.RECONNECTING)
        progressStar.setRunning(waitingState)

        if (publicMode) {
            tunnelLabel.text = context.getString(R.string.protection_label_dns_relay)
            dnsLabel.text = context.getString(R.string.protection_label_adguard_dns)
            backendLabel.text = context.getString(R.string.protection_label_mode)
            tunnelStatus.text = publicRelayLabel(snapshot.tunnel)
            dnsStatus.text = publicDnsLabel(snapshot.dns)
            backendStatus.text = context.getString(R.string.protection_value_public_mode)
            identity.visibility = View.GONE
        } else {
            tunnelLabel.text = context.getString(R.string.protection_label_vpn_tunnel)
            dnsLabel.text = context.getString(R.string.protection_label_dns_filtering)
            backendLabel.text = context.getString(R.string.protection_label_protection_server)
            tunnelStatus.text = snapshot.tunnel.label
            dnsStatus.text = snapshot.dns.label
            backendStatus.text = snapshot.backend.label
            identity.text = listOfNotNull(
                snapshot.assignedAddress?.let {
                    context.getString(R.string.protection_identity_address, it)
                },
                snapshot.policy?.let {
                    context.getString(R.string.protection_identity_policy, it)
                }
            ).joinToString(" · ").ifBlank {
                context.getString(R.string.protection_identity_none)
            }
            identity.visibility = View.VISIBLE
        }

        val privateDns = PrivateDns.warning(
            Settings.Global.getString(context.contentResolver, "private_dns_mode"),
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        )
        privateDnsWarning.text = privateDns.orEmpty()
        privateDnsWarning.visibility = if (privateDns == null) View.GONE else View.VISIBLE

        val failOpen = if (publicMode) {
            snapshot.tunnel in setOf(
                ProtectionState.ERROR,
                ProtectionState.VPN_CONFLICT,
                ProtectionState.PERMISSION_REQUIRED,
                ProtectionState.RECONNECTING
            )
        } else {
            snapshot.tunnel != ProtectionState.NOT_CONFIGURED &&
                snapshot.tunnel != ProtectionState.CONNECTED
        }
        if (failOpen) {
            failOpenWarning.text = if (publicMode) {
                context.getString(R.string.protection_fail_open_public)
            } else {
                context.getString(R.string.protection_fail_open_private)
            }
        }
        failOpenWarning.visibility = if (failOpen) View.VISIBLE else View.GONE

        val pairing = snapshot.pairing
        val waiting = !publicMode && pairing.status == PairingStatus.WAITING_FOR_ADMIN
        code.text = pairing.code.orEmpty()
        code.visibility = if (waiting) View.VISIBLE else View.GONE
        pairingExpiresAt = if (waiting) pairing.expiresAtMillis else null
        countdownHandler.removeCallbacks(countdownTick)
        if (waiting) {
            countdownTick.run()
        } else {
            pairStatus.setText("")
            pairStatus.visibility = View.GONE
        }
        cancelPair.visibility =
            if (summary.action == ProtectionAction.CANCEL_PAIRING) View.VISIBLE else View.GONE

        pairButton.visibility =
            if (!publicMode && (summary.action == ProtectionAction.PAIR ||
                    summary.action == ProtectionAction.RE_PAIR)
            ) {
                View.VISIBLE
            } else {
                View.GONE
            }
        pairButton.text = when (summary.action) {
            ProtectionAction.RE_PAIR -> context.getString(R.string.protection_repair_button)
            else -> when (pairing.status) {
                PairingStatus.DENIED -> context.getString(R.string.protection_try_again)
                PairingStatus.EXPIRED -> context.getString(R.string.protection_generate_code)
                PairingStatus.ERROR -> context.getString(R.string.protection_retry_pairing)
                else -> context.getString(R.string.protection_pair_button)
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
        connect.text = if (publicMode) {
            context.getString(R.string.protection_turn_on_adguard)
        } else {
            context.getString(R.string.protection_connect)
        }
        retry.visibility =
            if (summary.action == ProtectionAction.RETRY) View.VISIBLE else View.GONE
        disconnect.visibility = if (snapshot.tunnel in setOf(
                ProtectionState.CONNECTED,
                ProtectionState.RECONNECTING
            )
        ) View.VISIBLE else View.GONE
        reset.visibility = if (!publicMode && snapshot.tunnel in setOf(
                ProtectionState.NOT_CONFIGURED,
                ProtectionState.REVOKED
            )
        ) {
            View.GONE
        } else if (publicMode) {
            View.GONE
        } else {
            View.VISIBLE
        }
        usePublicButton.visibility = if (publicMode) View.GONE else View.VISIBLE
        usePrivateButton.visibility = if (publicMode) View.VISIBLE else View.GONE
    }

    override val root: View get() = this

    override fun focusFirst() {
        when {
            pairButton.visibility == View.VISIBLE -> pairButton.requestFocus()
            allowVpn.visibility == View.VISIBLE -> allowVpn.requestFocus()
            connect.visibility == View.VISIBLE -> connect.requestFocus()
            retry.visibility == View.VISIBLE -> retry.requestFocus()
            usePrivateButton.visibility == View.VISIBLE -> usePrivateButton.requestFocus()
            usePublicButton.visibility == View.VISIBLE -> usePublicButton.requestFocus()
            else -> back.requestFocus()
        }
    }

    override fun onDetachedFromWindow() {
        countdownHandler.removeCallbacks(countdownTick)
        progressStar.setRunning(false)
        super.onDetachedFromWindow()
    }

    private fun publicRelayLabel(state: ProtectionState): String = when (state) {
        ProtectionState.CONNECTED -> context.getString(R.string.status_connected)
        ProtectionState.CONNECTING, ProtectionState.RECONNECTING ->
            context.getString(R.string.status_starting)
        ProtectionState.DISCONNECTED, ProtectionState.NOT_CONFIGURED ->
            context.getString(R.string.status_off)
        ProtectionState.ERROR,
        ProtectionState.PERMISSION_REQUIRED,
        ProtectionState.VPN_CONFLICT ->
            context.getString(R.string.status_needs_attention)
        else -> state.label
    }

    private fun publicDnsLabel(state: ProtectionState): String = when (state) {
        ProtectionState.CONNECTED -> context.getString(R.string.status_verified)
        ProtectionState.ERROR -> context.getString(R.string.status_check_failed)
        else -> context.getString(R.string.status_not_verified)
    }

    private fun statusLabel(text: String): TextView = TextView(context).apply {
        this.text = text
        NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_primary)
    }

    private fun statusRow(label: TextView, value: TextView): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(NyotaTheme.color(context, R.color.nyota_surface))
                setStroke(dp(1), NyotaTheme.color(context, R.color.nyota_outline))
            }
            addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(value)
        }

    private fun statusValue(id: Int): TextView = TextView(context).apply {
        this.id = id
        text = context.getString(R.string.status_not_configured)
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_secondary)
        gravity = Gravity.END
    }

    private fun title(text: String): TextView = TextView(context).apply {
        this.text = text
        NyotaTheme.styleText(this, NyotaTheme.Type.PAGE_TITLE, R.color.nyota_text_primary)
        includeFontPadding = false
    }

    private fun bullet(text: String): TextView = TextView(context).apply {
        this.text = context.getString(R.string.protection_bullet, text)
        NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_secondary)
    }

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun wrapWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
