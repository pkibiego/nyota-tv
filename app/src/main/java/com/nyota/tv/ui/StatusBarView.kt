package com.nyota.tv.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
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
 * Top bar: brand, live status icons/chips and the two navigation entries "All apps" and
 * "Settings".
 */
class StatusBarView(context: Context) : LinearLayout(context) {

    var onOpenAllApps: () -> Unit = {}
    var onOpenSettings: () -> Unit = {}

    private val networkIcon = ImageView(context)
    private val networkView = TextView(context)
    private val clockView = TextView(context)
    private val protectionView = NyotaStatusChip(context)
    private val appsButton = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        context.getString(R.string.all_apps)
    ).apply {
        id = R.id.nav_all_apps
        setPadding(dp(14), 0, dp(16), 0)
    }
    private val settingsButton = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        context.getString(R.string.settings_title)
    )
        .apply {
            id = R.id.nav_settings
            setPadding(dp(14), 0, dp(16), 0)
        }
    private val handler = Handler(Looper.getMainLooper())

    private val clockTick = object : Runnable {
        override fun run() {
            clockView.text = currentTime()
            handler.postDelayed(this, 30_000)
        }
    }

    init {
        orientation = VERTICAL
        val background = NyotaTheme.color(context, R.color.nyota_background)
        setBackground(GradientDrawable().apply {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = intArrayOf(background, (0xD9 shl 24) or (background and 0x00FFFFFF))
        })

        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(48), 0, dp(48), 0)
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(
            View(context).apply {
                setBackgroundColor(NyotaTheme.color(context, R.color.nyota_outline))
            },
            LayoutParams(LayoutParams.MATCH_PARENT, dp(1))
        )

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
                text = context.getString(R.string.brand_wordmark)
                NyotaTheme.styleText(this, NyotaTheme.Type.WORDMARK, R.color.nyota_accent)
                includeFontPadding = false
            },
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(10)
            }
        )
        row.addView(brand, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        networkIcon.apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setColorFilter(NyotaTheme.color(context, R.color.nyota_text_secondary))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(networkIcon, LayoutParams(dp(22), dp(22)).apply {
            leftMargin = dp(20)
        })
        networkView.id = R.id.status_network
        NyotaTheme.styleText(networkView, NyotaTheme.Type.BODY, R.color.nyota_text_secondary)
        networkView.includeFontPadding = false
        networkView.gravity = Gravity.CENTER_VERTICAL
        row.addView(networkView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(8)
        })

        clockView.id = R.id.status_clock
        NyotaTheme.styleText(clockView, NyotaTheme.Type.CLOCK, R.color.nyota_text_primary)
        clockView.includeFontPadding = false
        clockView.gravity = Gravity.CENTER_VERTICAL
        row.addView(clockView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(20)
        })

        protectionView.id = R.id.status_protection
        protectionView.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        protectionView.set(context.getString(R.string.status_off), NyotaTone.NEUTRAL)
        row.addView(protectionView, LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)).apply {
            leftMargin = dp(20)
        })

        val appsIcon = context.getDrawable(R.drawable.ic_apps)?.mutate()?.apply {
            setTint(NyotaTheme.color(context, R.color.nyota_text_primary))
        }
        appsButton.setCompoundDrawablesWithIntrinsicBounds(appsIcon, null, null, null)
        appsButton.compoundDrawablePadding = dp(8)
        appsButton.contentDescription = context.getString(R.string.all_apps)

        val gear = context.getDrawable(R.drawable.ic_settings_gear)?.mutate()?.apply {
            setTint(NyotaTheme.color(context, R.color.nyota_text_primary))
        }
        settingsButton.setCompoundDrawablesWithIntrinsicBounds(gear, null, null, null)
        settingsButton.compoundDrawablePadding = dp(8)
        settingsButton.contentDescription = context.getString(R.string.settings_title)

        appsButton.setOnClickListener { onOpenAllApps() }
        row.addView(appsButton, navParams())
        settingsButton.setOnClickListener { onOpenSettings() }
        row.addView(settingsButton, navParams())
    }

    fun setNetwork(type: ConnectivityMonitor.NetworkType) {
        networkView.text = type.label
        networkIcon.setImageResource(
            when (type) {
                ConnectivityMonitor.NetworkType.WIFI -> R.drawable.ic_wifi
                ConnectivityMonitor.NetworkType.ETHERNET -> R.drawable.ic_ethernet
                ConnectivityMonitor.NetworkType.OFFLINE -> R.drawable.ic_network_off
            }
        )
        networkIcon.setColorFilter(NyotaTheme.color(context, R.color.nyota_text_secondary))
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
                        context.getString(R.string.status_needs_attention)
                    } else {
                        context.getString(R.string.status_connected)
                    }
                ProtectionState.CONNECTING, ProtectionState.RECONNECTING ->
                    context.getString(R.string.status_connecting)
                ProtectionState.PERMISSION_REQUIRED,
                ProtectionState.ERROR,
                ProtectionState.VPN_CONFLICT ->
                    context.getString(R.string.status_needs_attention)
                else -> context.getString(R.string.status_off)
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
