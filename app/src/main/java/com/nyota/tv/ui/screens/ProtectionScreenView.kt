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
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.ui.LauncherSectionView

class ProtectionScreenView(
    context: Context,
    private val onBackHome: () -> Unit
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tunnelStatus = statusValue(R.id.protection_tunnel_status)
    private val dnsStatus = statusValue(R.id.protection_dns_status)
    private val backendStatus = statusValue(R.id.protection_backend_status)
    private val setupButton = Button(context).apply {
        id = R.id.protection_setup_button
        text = "Set up protection"
        isEnabled = false
    }
    private val backButton = Button(context).apply {
        id = R.id.protection_back_home
        text = "Back to Home"
        isFocusable = true
        setOnClickListener { onBackHome() }
    }

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build()
    }

    fun bind(snapshot: ProtectionSnapshot) {
        tunnelStatus.text = snapshot.tunnel.label
        dnsStatus.text = snapshot.dns.label
        backendStatus.text = snapshot.backend.label
    }

    override val root: View get() = this

    override fun focusFirst() {
        backButton.requestFocus()
    }

    private fun build() {
        content.addView(title("Protection not set up", 30f), matchWrap(top = dp(4)))
        content.addView(
            body("Nyota Protect and Nyota Control must be installed and enrolled before a DNS tunnel can be configured."),
            matchWrap(top = dp(8))
        )

        content.addView(statusRow("VPN tunnel", tunnelStatus), matchWrap(top = dp(18)))
        content.addView(statusRow("DNS filtering", dnsStatus), matchWrap(top = dp(8)))
        content.addView(statusRow("Nyota Control backend", backendStatus), matchWrap(top = dp(8)))

        content.addView(setupButton, wrapWrap(top = dp(18)))
        content.addView(
            body("Requires Nyota Control and Nyota Protect. This build does not connect automatically."),
            matchWrap(top = dp(6))
        )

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
            bullet("First-party/in-stream ads, hard-coded IPs, Private DNS, and app-level DoH/DoT may bypass filtering."),
            matchWrap()
        )

        content.addView(backButton, wrapWrap(top = dp(22)))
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
