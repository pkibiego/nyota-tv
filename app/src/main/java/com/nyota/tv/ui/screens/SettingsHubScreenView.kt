package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.ui.LauncherSectionView

/**
 * Settings hub behind the top-bar gear. It replaces the two settings entries that used to
 * live in the left rail and keeps Protection reachable now that the rail is gone.
 */
class SettingsHubScreenView(
    context: Context,
    private val onOpenProtection: () -> Unit,
    private val onOpenQuickSettings: () -> Unit,
    private val onOpenSystemSettings: () -> Unit
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tiles = mutableListOf<View>()

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build()
    }

    override val root: View get() = this

    override fun focusFirst() {
        tiles.firstOrNull()?.requestFocus()
    }

    private fun build() {
        content.addView(TextView(context).apply {
            text = "Settings"
            textSize = 30f
            setTextColor(context.getColor(R.color.nyota_text_primary))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, matchWrap(top = dp(4)))

        content.addView(TextView(context).apply {
            text = "Protection, and shortcuts straight into the TV's own settings."
            textSize = 14f
            setTextColor(context.getColor(R.color.nyota_text_secondary))
        }, matchWrap(top = dp(6)))

        addTile(
            id = R.id.settings_hub_protection,
            title = "Protection",
            description = "Tunnel, DNS and pairing status",
            onOpen = onOpenProtection
        )
        addTile(
            id = R.id.settings_hub_quick_settings,
            title = "Quick Settings",
            description = "Wi-Fi, Bluetooth, display, sound and installed apps",
            onOpen = onOpenQuickSettings
        )
        addTile(
            id = R.id.settings_hub_system_settings,
            title = "System Settings",
            description = "Network, date & time, accessibility and about",
            onOpen = onOpenSystemSettings
        )
    }

    private fun addTile(id: Int, title: String, description: String, onOpen: () -> Unit) {
        val tile = LinearLayout(context).apply {
            this.id = id
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(18), dp(14), dp(18), dp(14))
            contentDescription = title
            background = tileBackground(focused = false)

            addView(TextView(context).apply {
                text = title
                textSize = 17f
                setTextColor(context.getColor(R.color.nyota_text_primary))
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            addView(TextView(context).apply {
                text = description
                textSize = 13f
                setTextColor(context.getColor(R.color.nyota_text_muted))
            })

            setOnFocusChangeListener { _, hasFocus ->
                background = tileBackground(focused = hasFocus)
            }
            setOnClickListener { onOpen() }
        }
        tiles += tile
        content.addView(tile, matchWrap(top = dp(10)))
    }

    private fun tileBackground(focused: Boolean): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(context.getColor(R.color.nyota_surface))
            if (focused) setStroke(dp(2), context.getColor(R.color.nyota_accent))
            else setStroke(dp(1), context.getColor(R.color.nyota_surface_elevated))
        }

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
