package com.nyota.tv.ui.screens

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.data.AppInfo
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionSummaryPolicy
import com.nyota.tv.protection.ProtectionTone
import com.nyota.tv.ui.AppTileGrid
import com.nyota.tv.ui.LauncherLayout
import com.nyota.tv.ui.LauncherSectionView
import com.nyota.tv.ui.kit.NyotaButton
import com.nyota.tv.ui.kit.NyotaSectionHeader
import com.nyota.tv.ui.kit.NyotaStatusChip
import com.nyota.tv.ui.kit.NyotaTheme
import com.nyota.tv.ui.kit.NyotaTone
import com.nyota.tv.ui.kit.nyotaCard

class HomeScreenView(
    context: Context,
    private val onLaunch: (AppInfo) -> Unit,
    private val onToggleFavourite: (AppInfo) -> Unit,
    private val onOpenProtection: () -> Unit,
    private val onOpenAllApps: () -> Unit
) : ScrollView(context), LauncherSectionView {

    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private val welcomeCard = nyotaCard(context, R.id.home_welcome_card).apply {
        addView(NyotaSectionHeader(context, "Welcome to Nyota TV"))
        addView(TextView(context).apply {
            text = "Open All apps to see everything on this TV. Press MENU or hold OK on an app " +
                "to add it to Favourites."
            NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_secondary)
            setPadding(0, dp(6), 0, dp(12))
        })
        addView(NyotaButton(context, NyotaButton.Variant.PRIMARY, "Browse all apps").apply {
            id = R.id.home_empty_browse
            setOnClickListener { onOpenAllApps() }
        })
    }

    private val favouritesHeading = NyotaSectionHeader(context, "Favourites")
    private val favouritesHint = TextView(context).apply {
        id = R.id.home_favourites_hint
        text = "Your favourite apps will appear here. Press MENU or hold OK on an app to add it."
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_muted)
        setPadding(dp(4), dp(8), dp(4), dp(8))
    }
    private val favouritesGrid = AppTileGrid(context).apply { id = R.id.home_favourites_grid }

    private val protectionStatus = NyotaStatusChip(context).apply {
        id = R.id.home_protection_status
    }
    private val protectionSummary = TextView(context).apply {
        NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_secondary)
    }
    private val protectionButton = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        "View protection"
    ).apply {
        id = R.id.home_protection_button
        setOnClickListener { onOpenProtection() }
    }
    private val protectionCard = nyotaCard(context, R.id.home_protection_card).apply {
        addView(protectionStatus)
        addView(
            protectionSummary,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        )
        addView(
            protectionButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )
    }

    private val gamesHeading = NyotaSectionHeader(context, "Games")
    private val gamesGrid = AppTileGrid(context).apply { id = R.id.home_games_grid }

    private val recentsHeading = NyotaSectionHeader(context, "Recently opened")
    private val recentsGrid = AppTileGrid(context).apply { id = R.id.home_apps_grid }
    private val recentsHint = TextView(context).apply {
        id = R.id.home_recents_hint
        text = "Apps you open will appear here."
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_muted)
        setPadding(dp(4), dp(8), dp(4), dp(8))
    }
    private val viewAllButton = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        "Browse all apps"
    ).apply {
        id = R.id.home_view_all_apps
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
            favouritesGrid.isShown && favouritesGrid.childCount > 0 ->
                favouritesGrid.getChildAt(0).requestFocus()
            gamesGrid.isShown && gamesGrid.childCount > 0 ->
                gamesGrid.getChildAt(0).requestFocus()
            recentsGrid.isShown && recentsGrid.childCount > 0 ->
                recentsGrid.getChildAt(0).requestFocus()
            welcomeCard.isShown ->
                welcomeCard.findViewById<View>(R.id.home_empty_browse).requestFocus()
            protectionButton.isShown -> protectionButton.requestFocus()
            else -> viewAllButton.requestFocus()
        }
    }

    private fun build() {
        content.addView(welcomeCard, matchWrap(top = dp(4)))
        content.addView(favouritesHeading, matchWrap(top = dp(8)))
        content.addView(favouritesHint, matchWrap())
        content.addView(favouritesGrid, matchWrap())

        content.addView(gamesHeading, matchWrap(top = dp(16)))
        content.addView(gamesGrid, matchWrap())

        content.addView(protectionCard, matchWrap(top = dp(16)))

        content.addView(recentsHeading, matchWrap(top = dp(16)))
        content.addView(recentsHint, matchWrap())
        content.addView(recentsGrid, matchWrap())
        content.addView(viewAllButton, wrapWrap(top = dp(10)))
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
        favouritesHeading.visibility = if (hasFavourites) View.VISIBLE else View.GONE
        favouritesHint.visibility = View.GONE
        favouritesGrid.visibility = if (hasFavourites) View.VISIBLE else View.GONE
        favouritesGrid.bind(
            favouriteApps, favourites, columns, tileWidth, onLaunch, onToggleFavourite
        )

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
        val hasRecents = recentApps.isNotEmpty()
        recentsHeading.visibility = if (hasRecents) View.VISIBLE else View.GONE
        recentsHint.visibility = View.GONE
        recentsGrid.visibility = if (hasRecents) View.VISIBLE else View.GONE
        recentsGrid.bind(recentApps, favourites, columns, tileWidth, onLaunch, onToggleFavourite)

        val showWelcome = !hasFavourites && !hasRecents
        welcomeCard.visibility = if (showWelcome) View.VISIBLE else View.GONE
        viewAllButton.visibility = if (showWelcome) View.GONE else View.VISIBLE

        val summary = ProtectionSummaryPolicy.summarize(snapshot)
        val tone = when (summary.tone) {
            ProtectionTone.SUCCESS -> NyotaTone.SUCCESS
            ProtectionTone.WARNING -> NyotaTone.WARNING
            ProtectionTone.ERROR -> NyotaTone.ERROR
            ProtectionTone.NEUTRAL -> NyotaTone.NEUTRAL
        }
        protectionStatus.set(summary.title, tone)
        protectionSummary.text = summary.detail
        // Once DNS filtering is genuinely up there is nothing to fix, so the card stops
        // taking space on the home screen. The top-bar chip still shows the state.
        protectionCard.visibility =
            if (ProtectionSummaryPolicy.isDnsFilteringActive(snapshot)) View.GONE
            else View.VISIBLE
    }

    private fun matchWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun wrapWrap(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
