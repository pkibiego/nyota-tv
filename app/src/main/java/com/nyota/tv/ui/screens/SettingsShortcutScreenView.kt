package com.nyota.tv.ui.screens

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.nyota.tv.R
import com.nyota.tv.system.SettingsLauncher
import com.nyota.tv.ui.LauncherSectionView
import com.nyota.tv.ui.kit.NyotaListRow
import com.nyota.tv.ui.kit.NyotaTheme

data class SettingsShortcut(
    val id: Int,
    val label: String,
    val description: String,
    val action: String,
    val iconRes: Int
)

open class SettingsShortcutScreenView(
    context: Context,
    title: String,
    private val shortcuts: List<SettingsShortcut>,
    private val launcher: SettingsLauncher
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(48), 0, dp(48), 0)
    }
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
            NyotaTheme.styleText(this, NyotaTheme.Type.PAGE_TITLE, R.color.nyota_text_primary)
            includeFontPadding = false
        }, matchWrap())

        content.addView(TextView(context).apply {
            text = context.getString(R.string.settings_shortcuts_subtitle)
            NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_secondary)
            setPadding(0, dp(6), 0, 0)
        }, matchWrap())

        shortcuts.forEach { shortcut ->
            val tile = NyotaListRow(
                context,
                shortcut.label,
                shortcut.description,
                shortcut.iconRes
            ).apply {
                id = shortcut.id
                setOnClickListener {
                    val result = launcher.open(shortcut.action)
                    if (result != SettingsLauncher.Result.DIRECT) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.settings_shortcut_unavailable),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            tiles += tile
            content.addView(tile, matchWrap(top = dp(10)))
        }
    }

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
