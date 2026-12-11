package com.nyota.tv.ui

import android.content.Context
import android.graphics.Typeface
import android.provider.Settings
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.diagnostics.PrivateDns
import com.nyota.tv.system.ConnectivityMonitor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Top bar: brand, live status chips and the two navigation entries that replaced the
 * left rail — "Other apps" and a gear that opens the settings hub.
 */
class StatusBarView(context: Context) : LinearLayout(context) {

    var onOpenAllApps: () -> Unit = {}
    var onOpenSettings: () -> Unit = {}

    private val networkView = TextView(context)
    private val clockView = TextView(context)
    private val protectionView = TextView(context)
    private val appsButton = navButton(context, "Other apps", R.id.nav_all_apps)
    private val settingsButton = ImageView(context)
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

        val brand = TextView(context).apply {
            text = "✦  NYOTA"
            textSize = 24f
            setTextColor(context.getColor(R.color.nyota_accent))
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }
        addView(brand, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        networkView.id = R.id.status_network
        styleStatus(networkView)
        addView(networkView)

        clockView.id = R.id.status_clock
        styleStatus(clockView)
        addView(clockView)

        protectionView.id = R.id.status_protection
        styleStatus(protectionView)
        protectionView.text = "● Not configured"
        addView(protectionView)

        appsButton.setOnClickListener { onOpenAllApps() }
        addView(appsButton, navParams())

        settingsButton.apply {
            id = R.id.nav_settings
            isFocusable = true
            isFocusableInTouchMode = true
            setImageResource(R.drawable.ic_settings_gear)
            contentDescription = "Settings"
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { onOpenSettings() }
            setOnFocusChangeListener { _, _ -> styleGear() }
            styleGear()
        }
        addView(settingsButton, navParams(square = true))
    }

    fun setNetwork(type: ConnectivityMonitor.NetworkType) {
        networkView.text = type.label
    }

    fun setProtection(snapshot: ProtectionSnapshot) {
        val privateDns = PrivateDns.chipSuffix(
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        )
        protectionView.text = "● ${snapshot.tunnel.label}${privateDns.orEmpty()}"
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

    private fun navButton(context: Context, text: String, id: Int): TextView =
        TextView(context).apply {
            this.id = id
            this.text = text
            textSize = 14f
            gravity = Gravity.CENTER
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(16), 0, dp(16), 0)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setOnFocusChangeListener { _, _ -> styleNav(this) }
            styleNav(this)
        }

    private fun styleNav(view: TextView) {
        val focused = view.isFocused
        view.setTextColor(
            context.getColor(
                if (focused) R.color.nyota_text_primary else R.color.nyota_text_secondary
            )
        )
        view.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(context.getColor(R.color.nyota_surface_elevated))
            if (focused) setStroke(dp(2), context.getColor(R.color.nyota_accent))
        }
    }

    private fun styleGear() {
        val focused = settingsButton.isFocused
        settingsButton.setColorFilter(
            context.getColor(
                if (focused) R.color.nyota_accent else R.color.nyota_text_secondary
            )
        )
        settingsButton.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(context.getColor(R.color.nyota_surface_elevated))
            if (focused) setStroke(dp(2), context.getColor(R.color.nyota_accent))
        }
    }

    private fun navParams(square: Boolean = false): LayoutParams =
        LayoutParams(if (square) dp(38) else LayoutParams.WRAP_CONTENT, dp(38)).apply {
            leftMargin = dp(12)
        }

    private fun styleStatus(view: TextView) {
        view.textSize = 13f
        view.setTextColor(context.getColor(R.color.nyota_text_secondary))
        view.gravity = Gravity.CENTER_VERTICAL
        view.setPadding(dp(20), 0, 0, 0)
    }

    private fun currentTime(): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
