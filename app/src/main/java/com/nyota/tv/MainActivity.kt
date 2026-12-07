package com.nyota.tv

import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.nyota.tv.data.AppInfo
import com.nyota.tv.data.AppRepository
import com.nyota.tv.data.FavoritesStore
import com.nyota.tv.ui.AppTileView

class MainActivity : android.app.Activity() {

    private lateinit var appRepository: AppRepository
    private lateinit var favoritesStore: FavoritesStore
    private lateinit var appsGrid: GridLayout
    private lateinit var favoritesGrid: GridLayout
    private lateinit var appCount: TextView
    private var apps: List<AppInfo> = emptyList()
    private var columns = 6

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appRepository = AppRepository(this)
        favoritesStore = FavoritesStore(this)
        columns = if (resources.configuration.screenWidthDp >= 1100) 7 else 5
        buildScreen()
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        if (::appRepository.isInitialized) loadApps()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.nyota_wallpaper)
            setPadding(dp(42), dp(20), dp(42), dp(20))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = TextView(this).apply {
            text = "✦  NYOTA"
            textSize = 24f
            setTextColor(getColor(R.color.nyota_accent))
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        header.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))

        val status = TextView(this).apply {
            text = "TV LAUNCHER  •  STAGE 1"
            textSize = 12f
            setTextColor(getColor(R.color.nyota_text_secondary))
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        header.addView(status)
        root.addView(header)

        val title = TextView(this).apply {
            text = "Your TV. Your space."
            textSize = 30f
            setTextColor(getColor(R.color.nyota_text_primary))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        val titleParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        titleParams.topMargin = dp(10)
        root.addView(title, titleParams)

        val subtitle = TextView(this).apply {
            text = "Your applications, ready when you are."
            textSize = 15f
            setTextColor(getColor(R.color.nyota_text_secondary))
        }
        root.addView(subtitle)

        val favHeading = sectionHeading("Favourites")
        val favHeadingParams = LinearLayout.LayoutParams(-1, dp(30))
        favHeadingParams.topMargin = dp(14)
        root.addView(favHeading, favHeadingParams)

        favoritesGrid = createGrid(columns).apply {
            id = R.id.favorites_grid
        }
        root.addView(favoritesGrid)

        val appsHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val appsHeading = sectionHeading("All applications")
        appsHeader.addView(appsHeading, LinearLayout.LayoutParams(0, dp(36), 1f))

        appCount = TextView(this).apply {
            id = R.id.app_count
            textSize = 12f
            setTextColor(getColor(R.color.nyota_text_muted))
        }
        appsHeader.addView(appCount)

        val refresh = Button(this).apply {
            id = R.id.refresh_button
            text = "Refresh"
            textSize = 12f
            isFocusable = true
            setOnClickListener { loadApps() }
        }
        val refreshParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(42)
        )
        refreshParams.leftMargin = dp(12)
        appsHeader.addView(refresh, refreshParams)

        val appsHeaderParams = LinearLayout.LayoutParams(-1, dp(44))
        appsHeaderParams.topMargin = dp(8)
        root.addView(appsHeader, appsHeaderParams)

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        appsGrid = createGrid(columns).apply {
            id = R.id.apps_grid
        }
        scroll.addView(appsGrid)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        setContentView(root)
    }

    private fun loadApps() {
        apps = appRepository.getLaunchableApps()
        appCount.text = "${apps.size} installed"
        renderGrids()
    }

    private fun renderGrids() {
        appsGrid.removeAllViews()
        favoritesGrid.removeAllViews()

        val favorites = favoritesStore.getFavorites()
        val favoriteApps = apps.filter { favorites.contains(it.packageName) }

        favoriteApps.forEach { app ->
            addAppTile(favoritesGrid, app, true)
        }

        apps.forEach { app ->
            addAppTile(appsGrid, app, favorites.contains(app.packageName))
        }

        if (favoriteApps.isEmpty()) {
            val hint = TextView(this).apply {
                text = "Your favourite apps will appear here. Focus an app and press MENU to add it."
                textSize = 13f
                setTextColor(getColor(R.color.nyota_text_muted))
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }
            favoritesGrid.addView(hint, GridLayout.LayoutParams().apply {
                columnSpec = GridLayout.spec(0, columns, 1f)
                width = 0
            })
        }

        if (apps.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.empty_apps)
                textSize = 16f
                setTextColor(getColor(R.color.nyota_text_secondary))
                setPadding(0, dp(20), 0, dp(20))
            }
            appsGrid.addView(empty)
        }
    }

    private fun addAppTile(grid: GridLayout, app: AppInfo, favorite: Boolean) {
        val tile = AppTileView(this).apply {
            bind(app, favorite)
            setOnClickListener {
                if (!appRepository.launch(app.packageName)) {
                    Toast.makeText(
                        this@MainActivity,
                        "Unable to launch ${app.label}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            setOnLongClickListener {
                val nowFavorite = favoritesStore.toggle(app.packageName)
                Toast.makeText(
                    this@MainActivity,
                    if (nowFavorite) getString(R.string.favorite_added)
                    else getString(R.string.favorite_removed),
                    Toast.LENGTH_SHORT
                ).show()
                renderGrids()
                true
            }
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_UP &&
                    (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_BUTTON_Y)
                ) {
                    val nowFavorite = favoritesStore.toggle(app.packageName)
                    Toast.makeText(
                        this@MainActivity,
                        if (nowFavorite) getString(R.string.favorite_added)
                        else getString(R.string.favorite_removed),
                        Toast.LENGTH_SHORT
                    ).show()
                    renderGrids()
                    true
                } else {
                    false
                }
            }
        }

        val tileWidth = (
            resources.displayMetrics.widthPixels -
                dp(42) * 2 -
                dp(5) * 2 * columns
            ) / columns
        val params = GridLayout.LayoutParams().apply {
            width = tileWidth
            height = dp(132)
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1)
            setMargins(dp(5), dp(5), dp(5), dp(5))
        }
        grid.addView(tile, params)
    }

    private fun createGrid(columnCount: Int): GridLayout =
        GridLayout(this).apply {
            this.columnCount = columnCount
            rowCount = GridLayout.UNDEFINED
            useDefaultMargins = false
            alignmentMode = GridLayout.ALIGN_BOUNDS
        }

    private fun sectionHeading(text: String): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 19f
            setTextColor(getColor(R.color.nyota_text_primary))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
