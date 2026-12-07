package com.nyota.tv.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.system.ConnectivityMonitor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StatusBarView(context: Context) : LinearLayout(context) {

    private val networkView = TextView(context)
    private val clockView = TextView(context)
    private val protectionView = TextView(context)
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
    }

    fun setNetwork(type: ConnectivityMonitor.NetworkType) {
        networkView.text = type.label
    }

    fun setProtection(snapshot: ProtectionSnapshot) {
        protectionView.text = "● ${snapshot.tunnel.label}"
    }

    fun startClock() {
        handler.removeCallbacks(clockTick)
        clockTick.run()
    }

    fun stopClock() {
        handler.removeCallbacks(clockTick)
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
