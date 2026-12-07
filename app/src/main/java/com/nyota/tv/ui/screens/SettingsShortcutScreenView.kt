package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.nyota.tv.R
import com.nyota.tv.system.SettingsLauncher
import com.nyota.tv.ui.LauncherSectionView

data class SettingsShortcut(
    val id: Int,
    val label: String,
    val description: String,
    val action: String
)

open class SettingsShortcutScreenView(
    context: Context,
    title: String,
    private val shortcuts: List<SettingsShortcut>,
    private val launcher: SettingsLauncher
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tiles = mutableListOf<View>()

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build(title)
    }

    override val root: View get() = this

    override fun focusFirst() {
        tiles.firstOrNull()?.requestFocus()
    }

    private fun build(title: String) {
        content.addView(TextView(context).apply {
            text = title
            textSize = 30f
            setTextColor(context.getColor(R.color.nyota_text_primary))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, matchWrap(top = dp(4)))

        content.addView(TextView(context).apply {
            text = "These shortcut to the TV's native Android settings. Nyota does not fake or silently change restricted settings."
            textSize = 14f
            setTextColor(context.getColor(R.color.nyota_text_secondary))
        }, matchWrap(top = dp(6)))

        shortcuts.forEach { shortcut ->
            val tile = shortcutTile(shortcut)
            tiles += tile
            content.addView(tile, matchWrap(top = dp(10)))
        }
    }

    private fun shortcutTile(shortcut: SettingsShortcut): LinearLayout =
        LinearLayout(context).apply {
            id = shortcut.id
            orientation = LinearLayout.VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(18), dp(14), dp(18), dp(14))
            contentDescription = shortcut.label
            background = tileBackground(focused = false)

            addView(TextView(context).apply {
                text = shortcut.label
                textSize = 17f
                setTextColor(context.getColor(R.color.nyota_text_primary))
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            addView(TextView(context).apply {
                text = shortcut.description
                textSize = 13f
                setTextColor(context.getColor(R.color.nyota_text_muted))
            })

            setOnFocusChangeListener { _, hasFocus ->
                background = tileBackground(focused = hasFocus)
            }
            setOnClickListener {
                val result = launcher.open(shortcut.action)
                if (result != SettingsLauncher.Result.DIRECT) {
                    Toast.makeText(
                        context,
                        "This TV does not expose that settings screen directly",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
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
