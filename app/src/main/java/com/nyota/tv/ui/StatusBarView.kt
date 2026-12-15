package com.nyota.tv.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionMode
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionState
import com.nyota.tv.protection.ProtectionSummaryPolicy
import com.nyota.tv.protection.ProtectionTone
import com.nyota.tv.protection.diagnostics.PrivateDns
import com.nyota.tv.system.ConnectivityMonitor
import com.nyota.tv.ui.kit.NyotaButton
import com.nyota.tv.ui.kit.NyotaStatusChip
import com.nyota.tv.ui.kit.NyotaTheme
import com.nyota.tv.ui.kit.NyotaTone
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Top bar: brand, live status chips and the two navigation entries that replaced the left
 * rail — "All apps" and "Settings".
 */
class StatusBarView(context: Context) : LinearLayout(context) {

    var onOpenAllApps: () -> Unit = {}
    var onOpenSettings: () -> Unit = {}

    private val networkView = TextView(context)
    private val clockView = TextView(context)
    private val protectionView = NyotaStatusChip(context)
    private val appsButton = NyotaButton(context, NyotaButton.Variant.SECONDARY, "All apps").apply {
        id = R.id.nav_all_apps
        setPadding(dp(18), 0, dp(18), 0)
    }
    private val settingsButton = NyotaButton(context, NyotaButton.Variant.SECONDARY, "Settings")
        .apply {
            id = R.id.nav_settings
            setPadding(dp(14), 0, dp(18), 0)
        }
    private val handler = Handler(Looper.getMainLooper())

    private val clockTick = object : Runnable {
        override fun run() {
            clockView.text = currentTime()
            handler.postDelayed(this, 30_000)
        }
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(32), 0, dp(32), 0)

        val brand = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(
            ImageView(context).apply {
                setImageResource(R.drawable.nyota_star_mark)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setColorFilter(NyotaTheme.color(context, R.color.nyota_accent))
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LayoutParams(dp(22), dp(22))
        )
        brand.addView(
            TextView(context).apply {
                text = "NYOTA"
                NyotaTheme.styleText(this, NyotaTheme.Type.WORDMARK, R.color.nyota_accent)
                includeFontPadding = false
            },
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(10)
            }
        )
        addView(brand, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        networkView.id = R.id.status_network
        styleStatus(networkView)
        addView(networkView)

        clockView.id = R.id.status_clock
        styleStatus(clockView)
        addView(clockView)

        protectionView.id = R.id.status_protection
        protectionView.set("Off", NyotaTone.NEUTRAL)
        addView(protectionView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(20)
        })

        val gear = context.getDrawable(R.drawable.ic_settings_gear)?.mutate()?.apply {
            setTint(NyotaTheme.color(context, R.color.nyota_text_primary))
        }
        settingsButton.setCompoundDrawablesWithIntrinsicBounds(gear, null, null, null)
        settingsButton.compoundDrawablePadding = dp(8)
        settingsButton.contentDescription = "Settings"

        appsButton.setOnClickListener { onOpenAllApps() }
        addView(appsButton, navParams())
        settingsButton.setOnClickListener { onOpenSettings() }
        addView(settingsButton, navParams())
    }

    fun setNetwork(type: ConnectivityMonitor.NetworkType) {
        networkView.text = type.label
    }

    fun setProtection(snapshot: ProtectionSnapshot) {
        val privateDns = PrivateDns.chipSuffix(
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        )
        val summary = ProtectionSummaryPolicy.summarize(snapshot)
        val tone = when (summary.tone) {
            ProtectionTone.SUCCESS -> NyotaTone.SUCCESS
            ProtectionTone.WARNING -> NyotaTone.WARNING
            ProtectionTone.ERROR -> NyotaTone.ERROR
            ProtectionTone.NEUTRAL -> NyotaTone.NEUTRAL
        }
        val text = if (snapshot.mode == ProtectionMode.PUBLIC_ADGUARD) {
            val base = when (snapshot.tunnel) {
                ProtectionState.CONNECTED ->
                    if (summary.tone == ProtectionTone.WARNING ||
                        summary.tone == ProtectionTone.ERROR
                    ) {
                        "Needs attention"
                    } else {
                        "Connected"
                    }
                ProtectionState.CONNECTING, ProtectionState.RECONNECTING -> "Connecting"
                ProtectionState.PERMISSION_REQUIRED,
                ProtectionState.ERROR,
                ProtectionState.VPN_CONFLICT -> "Needs attention"
                else -> "Off"
            }
            base + privateDns.orEmpty()
        } else {
            snapshot.tunnel.label + privateDns.orEmpty()
        }
        protectionView.set(text, tone)
    }

    fun startClock() {
        handler.removeCallbacks(clockTick)
        clockTick.run()
    }

    fun stopClock() {
        handler.removeCallbacks(clockTick)
    }

    /** First entry of the bar, used when BACK cannot go any deeper. */
    fun focusFirst() {
        appsButton.requestFocus()
    }

    /** True when the bar or one of its entries owns the focus. */
    fun hasFocusWithin(): Boolean = hasFocus()

    private fun styleStatus(view: TextView) {
        NyotaTheme.styleText(view, NyotaTheme.Type.CAPTION, R.color.nyota_text_secondary)
        view.gravity = Gravity.CENTER_VERTICAL
        view.includeFontPadding = false
        view.setPadding(dp(20), 0, 0, 0)
    }

    private fun navParams(): LayoutParams =
        LayoutParams(LayoutParams.WRAP_CONTENT, dp(44)).apply {
            leftMargin = dp(12)
        }

    private fun currentTime(): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
    }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
