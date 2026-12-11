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
import com.nyota.tv.data.AppInfo
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionSummaryPolicy
import com.nyota.tv.ui.AppTileGrid
import com.nyota.tv.ui.LauncherLayout
import com.nyota.tv.ui.LauncherSectionView

class HomeScreenView(
    context: Context,
    private val onLaunch: (AppInfo) -> Unit,
    private val onToggleFavourite: (AppInfo) -> Unit,
    private val onOpenProtection: () -> Unit,
    private val onOpenAllApps: () -> Unit
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val favouritesHint = TextView(context).apply {
        id = R.id.home_favourites_hint
        text = "Your favourite apps will appear here. Focus an app and press MENU to add it."
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_text_muted))
        setPadding(dp(4), dp(8), dp(4), dp(8))
    }
    private val favouritesGrid = AppTileGrid(context).apply { id = R.id.home_favourites_grid }
    private val protectionStatus = TextView(context).apply {
        id = R.id.home_protection_status
        textSize = 15f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }
    private val protectionSummary = TextView(context).apply {
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_text_muted))
    }
    private val protectionButton = Button(context).apply {
        id = R.id.home_protection_button
        text = "View protection"
        isFocusable = true
        setOnClickListener { onOpenProtection() }
    }
    private val gamesHeading = heading("Games")
    private val gamesGrid = AppTileGrid(context).apply { id = R.id.home_games_grid }
    private val protectionCard = LinearLayout(context).apply {
        id = R.id.home_protection_card
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(14), dp(18), dp(14))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(context.getColor(R.color.nyota_surface))
            setStroke(dp(1), context.getColor(R.color.nyota_surface_elevated))
        }
    }
    private val recentsGrid = AppTileGrid(context).apply { id = R.id.home_apps_grid }
    private val recentsHint = TextView(context).apply {
        id = R.id.home_recents_hint
        text = "Apps you open will appear here."
        textSize = 13f
        setTextColor(context.getColor(R.color.nyota_text_muted))
        setPadding(dp(4), dp(8), dp(4), dp(8))
    }
    private val viewAllButton = Button(context).apply {
        id = R.id.home_view_all_apps
        text = "Browse all apps"
        isFocusable = true
        setOnClickListener { onOpenAllApps() }
    }

    private var apps: List<AppInfo> = emptyList()
    private var favourites: Set<String> = emptySet()
    private var recents: List<String> = emptyList()

    init {
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        build()
    }

    fun bind(
        apps: List<AppInfo>,
        favourites: Set<String>,
        recents: List<String>,
        snapshot: ProtectionSnapshot
    ) {
        this.apps = apps
        this.favourites = favourites
        this.recents = recents
        render(snapshot)
    }

    override val root: View get() = this

    override fun focusFirst() {
        when {
            favouritesGrid.childCount > 0 -> favouritesGrid.getChildAt(0).requestFocus()
            gamesGrid.childCount > 0 -> gamesGrid.getChildAt(0).requestFocus()
            recentsGrid.childCount > 0 -> recentsGrid.getChildAt(0).requestFocus()
            protectionButton.isShown -> protectionButton.requestFocus()
            else -> viewAllButton.requestFocus()
        }
    }

    private fun build() {
        content.addView(title("Your TV. Your space.", 30f), matchWrap(top = dp(4)))
        content.addView(subtitle("Your applications, ready when you are."), matchWrap())
        content.addView(heading("Favourites"), matchHeight(dp(30), top = dp(10)))
        content.addView(favouritesHint, matchWrap())
        content.addView(favouritesGrid, matchWrap())

        content.addView(gamesHeading, matchHeight(dp(30), top = dp(16)))
        content.addView(gamesGrid, matchWrap())

        protectionCard.addView(heading("Protection"))
        protectionCard.addView(protectionStatus, matchWrap(top = dp(6)))
        protectionCard.addView(protectionSummary, matchWrap(top = dp(4)))
        protectionCard.addView(protectionButton, wrapWrap(top = dp(10)))
        content.addView(protectionCard, matchWrap(top = dp(16)))

        content.addView(heading("Recently opened"), matchHeight(dp(30), top = dp(16)))
        content.addView(recentsHint, matchWrap())
        content.addView(recentsGrid, matchWrap())
        content.addView(viewAllButton, wrapWrap(top = dp(8)))
    }

    private fun render(snapshot: ProtectionSnapshot) {
        val columns = LauncherLayout.columnsForScreen(resources.configuration.screenWidthDp)
        val contentWidth = LauncherLayout.contentWidthPx(
            resources.displayMetrics.widthPixels,
            resources.configuration.screenWidthDp,
            resources.displayMetrics.density
        )
        val tileWidth = LauncherLayout.tileWidthPx(contentWidth, columns, dp(5))

        val favouriteApps = apps.filter { it.packageName in favourites }
        val hasFavourites = favouriteApps.isNotEmpty()
        favouritesHint.visibility = if (hasFavourites) View.GONE else View.VISIBLE
        favouritesGrid.visibility = if (hasFavourites) View.VISIBLE else View.GONE
        favouritesGrid.bind(favouriteApps, favourites, columns, tileWidth, onLaunch, onToggleFavourite)

        val games = apps.filter { it.isGame }
        val hasGames = games.isNotEmpty()
        gamesHeading.visibility = if (hasGames) View.VISIBLE else View.GONE
        gamesGrid.visibility = if (hasGames) View.VISIBLE else View.GONE
        gamesGrid.bind(games, favourites, columns, tileWidth, onLaunch, onToggleFavourite)

        val byPackage = apps.associateBy { it.packageName }
        val recentApps = recents
            .mapNotNull { byPackage[it] }
            .filter { it.packageName !in favourites }
            .take(columns * 2)
        recentsHint.visibility = if (recentApps.isEmpty()) View.VISIBLE else View.GONE
        recentsGrid.visibility = if (recentApps.isEmpty()) View.GONE else View.VISIBLE
        recentsGrid.bind(recentApps, favourites, columns, tileWidth, onLaunch, onToggleFavourite)

        val summary = ProtectionSummaryPolicy.summarize(snapshot)
        protectionStatus.text = "● ${summary.title}"
        protectionSummary.text = summary.detail
        // Once DNS filtering is genuinely up there is nothing to fix, so the card stops
        // taking a third of the home screen. The top-bar chip still shows the state.
        protectionCard.visibility =
            if (ProtectionSummaryPolicy.isDnsFilteringActive(snapshot)) View.GONE
            else View.VISIBLE
    }

    private fun title(text: String, size: Float): TextView = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun subtitle(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 15f
        setTextColor(context.getColor(R.color.nyota_text_secondary))
    }

    private fun heading(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 19f
        setTextColor(context.getColor(R.color.nyota_text_primary))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun matchHeight(height: Int, top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        height
    ).apply { topMargin = top }

    private fun wrapWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
