package com.nyota.tv.ui

import android.content.Context
import android.view.KeyEvent
import android.widget.GridLayout
import com.nyota.tv.data.AppInfo

class AppTileGrid(context: Context) : GridLayout(context) {

    init {
        rowCount = UNDEFINED
        useDefaultMargins = false
        alignmentMode = ALIGN_BOUNDS
    }

    fun bind(
        apps: List<AppInfo>,
        favourites: Set<String>,
        columns: Int,
        tileWidthPx: Int,
        onLaunch: (AppInfo) -> Unit,
        onToggleFavourite: (AppInfo) -> Unit
    ) {
        val focusedPackage = (findFocus() as? android.view.View)?.tag as? String
        removeAllViews()
        columnCount = columns
        val tiles = mutableMapOf<String, AppTileView>()
        apps.forEach { app ->
            val tile = AppTileView(context).apply {
                tag = app.packageName
                bind(app, app.packageName in favourites)
                setOnClickListener { onLaunch(app) }
                setOnLongClickListener {
                    onToggleFavourite(app)
                    true
                }
                setOnKeyListener { _, keyCode, event ->
                    val handled = event.action == KeyEvent.ACTION_UP &&
                        (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_BUTTON_Y)
                    if (handled) onToggleFavourite(app)
                    handled
                }
            }
            tiles[app.packageName] = tile
            addView(tile, LayoutParams().apply {
                width = tileWidthPx
                height = dp(132)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            })
        }
        if (focusedPackage != null) {
            post { tiles[focusedPackage]?.requestFocus() }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
