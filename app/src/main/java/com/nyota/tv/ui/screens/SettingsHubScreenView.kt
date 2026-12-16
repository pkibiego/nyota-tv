package com.nyota.tv.ui.screens

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.ui.LauncherSectionView
import com.nyota.tv.ui.kit.NyotaListRow
import com.nyota.tv.ui.kit.NyotaTheme

/**
 * Settings hub behind the top-bar Settings button: Protection and shortcuts into the TV's
 * own Android settings.
 */
class SettingsHubScreenView(
    context: Context,
    private val onOpenProtection: () -> Unit,
    private val onOpenQuickSettings: () -> Unit,
    private val onOpenSystemSettings: () -> Unit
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
        build()
    }

    override val root: View get() = this

    override fun focusFirst() {
        tiles.firstOrNull()?.requestFocus()
    }

    private fun build() {
        content.addView(TextView(context).apply {
            text = context.getString(R.string.settings_title)
            NyotaTheme.styleText(this, NyotaTheme.Type.PAGE_TITLE, R.color.nyota_text_primary)
            includeFontPadding = false
        }, matchWrap())

        content.addView(TextView(context).apply {
            text = context.getString(R.string.settings_subtitle)
            NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_secondary)
            setPadding(0, dp(6), 0, 0)
        }, matchWrap())

        addTile(
            id = R.id.settings_hub_protection,
            title = context.getString(R.string.protection_title),
            description = context.getString(R.string.settings_protection_desc),
            iconRes = R.drawable.ic_shield_check,
            onOpen = onOpenProtection
        )
        addTile(
            id = R.id.settings_hub_quick_settings,
            title = context.getString(R.string.settings_tv_shortcuts),
            description = context.getString(R.string.settings_tv_shortcuts_desc),
            iconRes = R.drawable.ic_wifi,
            onOpen = onOpenQuickSettings
        )
        addTile(
            id = R.id.settings_hub_system_settings,
            title = context.getString(R.string.settings_system_settings),
            description = context.getString(R.string.settings_system_settings_desc),
            iconRes = R.drawable.ic_settings_gear,
            onOpen = onOpenSystemSettings
        )
    }

    private fun addTile(
        id: Int,
        title: String,
        description: String,
        iconRes: Int,
        onOpen: () -> Unit
    ) {
        val tile = NyotaListRow(context, title, description, iconRes).apply {
            this.id = id
            setOnClickListener { onOpen() }
        }
        tiles += tile
        content.addView(tile, matchWrap(top = dp(10)))
    }

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
