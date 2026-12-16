package com.nyota.tv.ui.screens

import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.data.AppInfo
import com.nyota.tv.protection.ProtectionSnapshot
import com.nyota.tv.protection.ProtectionSummaryPolicy
import com.nyota.tv.protection.ProtectionTone
import com.nyota.tv.ui.AppCardView
import com.nyota.tv.ui.AppTileRow
import com.nyota.tv.ui.LauncherLayout
import com.nyota.tv.ui.LauncherSectionView
import com.nyota.tv.ui.TvRowScrollView
import com.nyota.tv.ui.kit.NyotaButton
import com.nyota.tv.ui.kit.NyotaKeyHint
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
) : FrameLayout(context), LauncherSectionView {

    /** Focus callback used by the shell when UP leaves the first Home row. */
    var onRequestTopBarFocus: (() -> Unit)? = null

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
        setPadding(0, 0, 0, dp(32))
    }
    private val scrollView = ScrollView(context)
    private val keyHint = NyotaKeyHint(context)
    private var focusedCard: AppCardView? = null
    private var hintSuppressedUntilIdle = false
    private val idleHandler = Handler(Looper.getMainLooper())
    private val idleReTeach = Runnable {
        hintSuppressedUntilIdle = false
        val card = focusedCard
        if (card != null && isShown && !keyHintOverlaps(card)) {
            keyHint.setVisible(true)
        }
    }
    private val rowToggleFavourite: (AppInfo) -> Unit = { app ->
        hintSuppressedUntilIdle = true
        idleHandler.removeCallbacks(idleReTeach)
        keyHint.setVisible(false)
        idleHandler.postDelayed(idleReTeach, IDLE_RE_TEACH_MS)
        onToggleFavourite(app)
    }

    private val welcomeCard = nyotaCard(context, R.id.home_welcome_card).apply {
        addView(NyotaSectionHeader(context, context.getString(R.string.home_welcome_title)))
        addView(TextView(context).apply {
            text = context.getString(R.string.home_welcome_body)
            NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_secondary)
            setPadding(0, dp(6), 0, dp(12))
        })
        addView(NyotaButton(
            context,
            NyotaButton.Variant.PRIMARY,
            context.getString(R.string.home_browse_all_apps)
        ).apply {
            id = R.id.home_empty_browse
            setOnClickListener { onOpenAllApps() }
        })
    }

    private val favouritesHeader = sectionHeader(
        context.getString(R.string.home_favourites)
    )
    private val favouritesCount = countView()
    private val favouritesRow = AppTileRow(context).apply { id = R.id.home_favourites_grid }
    private val favouritesScroll = rowScroll(favouritesRow)
    private val favouritesHint = TextView(context).apply {
        id = R.id.home_favourites_hint
        text = context.getString(R.string.home_favourites_hint)
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_muted)
        visibility = View.GONE
    }

    private val gamesHeader = sectionHeader(
        context.getString(R.string.home_games)
    )
    private val gamesCount = countView()
    private val gamesRow = AppTileRow(context).apply { id = R.id.home_games_grid }
    private val gamesScroll = rowScroll(gamesRow)

    private val protectionIcon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val protectionStatus = NyotaStatusChip(context).apply {
        id = R.id.home_protection_status
    }
    private val protectionSummary = TextView(context).apply {
        NyotaTheme.styleText(this, NyotaTheme.Type.SECONDARY, R.color.nyota_text_secondary)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        includeFontPadding = false
    }
    private val protectionButton = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        context.getString(R.string.home_view_protection)
    ).apply {
        id = R.id.home_protection_button
        setOnClickListener { onOpenProtection() }
    }
    private val protectionStrip = LinearLayout(context).apply {
        id = R.id.home_protection_card
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56)
        setPadding(dp(16), dp(8), dp(16), dp(8))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(NyotaTheme.color(context, R.color.nyota_surface))
            setStroke(dp(1), NyotaTheme.color(context, R.color.nyota_outline))
        }
        addView(protectionIcon, LinearLayout.LayoutParams(dp(22), dp(22)).apply {
            rightMargin = dp(10)
        })
        addView(protectionStatus, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        addView(protectionSummary, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(12)
            rightMargin = dp(12)
        })
        addView(protectionButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(44)
        ))
    }

    private val recentsHeader = sectionHeader(
        context.getString(R.string.home_recents)
    )
    private val recentsCount = countView()
    private val recentsRow = AppTileRow(context).apply { id = R.id.home_apps_grid }
    private val recentsScroll = rowScroll(recentsRow)
    private val recentsHint = TextView(context).apply {
        id = R.id.home_recents_hint
        text = context.getString(R.string.home_recents_hint)
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_muted)
        visibility = View.GONE
    }

    private val viewAllButton = NyotaButton(
        context,
        NyotaButton.Variant.SECONDARY,
        context.getString(R.string.home_browse_all_apps)
    ).apply {
        id = R.id.home_view_all_apps
        setOnClickListener { onOpenAllApps() }
    }

    private var apps: List<AppInfo> = emptyList()
    private var favourites: Set<String> = emptySet()
    private var recents: List<String> = emptyList()
    private var firstVisibleRowScroll: TvRowScrollView? = null
    private val lastFocusedCard = mutableMapOf<Int, String?>()

    init {
        clipChildren = false
        clipToPadding = false
        scrollView.apply {
            clipChildren = false
            clipToPadding = false
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        addView(scrollView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(
            keyHint,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, dp(24), dp(24))
            }
        )
        scrollView.setOnScrollChangeListener { _, _, _, _, _ -> updateKeyHint(focusedCard) }
        build()
        installVerticalNavigation(protectionButton, HomeSection.PROTECTION)
        installVerticalNavigation(viewAllButton, HomeSection.BROWSE_ALL)
        welcomeCard.findViewById<View>(R.id.home_empty_browse)?.let {
            installVerticalNavigation(it, HomeSection.WELCOME)
        }
    }

    fun bind(
        apps: List<AppInfo>,
        favourites: Set<String>,
        recents: List<String>,
        snapshot: ProtectionSnapshot,
        @Suppress("UNUSED_PARAMETER") hintSeen: Boolean = false
    ) {
        this.apps = apps
        this.favourites = favourites
        this.recents = recents
        render(snapshot)
    }

    override val root: View get() = this

    override fun focusFirst() {
        when {
            favouritesScroll.isShown && favouritesRow.childCount > 0 ->
                favouritesRow.getChildAt(0).requestFocus()
            gamesScroll.isShown && gamesRow.childCount > 0 ->
                gamesRow.getChildAt(0).requestFocus()
            recentsScroll.isShown && recentsRow.childCount > 0 ->
                recentsRow.getChildAt(0).requestFocus()
            welcomeCard.isShown ->
                welcomeCard.findViewById<View>(R.id.home_empty_browse).requestFocus()
            protectionButton.isShown -> protectionButton.requestFocus()
            else -> viewAllButton.requestFocus()
        }
    }

    private fun build() {
        content.addView(welcomeCard, welcomeParams())

        addSection(favouritesHeader, favouritesCount, favouritesRow, favouritesScroll)
        content.addView(favouritesHint, wrapParams())

        addSection(gamesHeader, gamesCount, gamesRow, gamesScroll)

        content.addView(protectionStrip, stripParams())

        addSection(recentsHeader, recentsCount, recentsRow, recentsScroll)
        content.addView(recentsHint, wrapParams())
        content.addView(viewAllButton, buttonParams())
    }

    private fun addSection(
        headerRow: LinearLayout,
        count: TextView,
        row: AppTileRow,
        scroll: TvRowScrollView
    ) {
        headerRow.addView(count)
        content.addView(headerRow, headerParams())
        content.addView(scroll, rowParams())
    }

    private fun render(snapshot: ProtectionSnapshot) {
        val visibleCards = LauncherLayout.visibleCardsFor(
            resources.configuration.screenWidthDp
        )
        val cardWidthPx = LauncherLayout.homeRowCardWidthPx(
            resources.displayMetrics.widthPixels,
            dp(48),
            dp(12),
            visibleCards
        )

        val favouriteApps = apps.filter { it.packageName in favourites }
        val hasFavourites = favouriteApps.isNotEmpty()
        favouritesHeader.visibility = if (hasFavourites) View.VISIBLE else View.GONE
        favouritesCount.text = resources.getQuantityString(
            R.plurals.home_apps_count,
            favouriteApps.size,
            favouriteApps.size
        )
        favouritesScroll.visibility = if (hasFavourites) View.VISIBLE else View.GONE
        favouritesRow.visibility = if (hasFavourites) View.VISIBLE else View.GONE
        favouritesRow.bind(
            favouriteApps, favourites, cardWidthPx, onLaunch, rowToggleFavourite
        )

        val games = apps.filter { it.isGame }
        val hasGames = games.isNotEmpty()
        gamesHeader.visibility = if (hasGames) View.VISIBLE else View.GONE
        gamesCount.text = resources.getQuantityString(
            R.plurals.home_apps_count,
            games.size,
            games.size
        )
        gamesScroll.visibility = if (hasGames) View.VISIBLE else View.GONE
        gamesRow.visibility = if (hasGames) View.VISIBLE else View.GONE
        gamesRow.bind(games, favourites, cardWidthPx, onLaunch, rowToggleFavourite)

        val byPackage = apps.associateBy { it.packageName }
        val recentApps = recents
            .mapNotNull { byPackage[it] }
            .filter { it.packageName !in favourites }
            .take(12)
        val hasRecents = recentApps.isNotEmpty()
        recentsHeader.visibility = if (hasRecents) View.VISIBLE else View.GONE
        recentsCount.text = resources.getQuantityString(
            R.plurals.home_apps_count,
            recentApps.size,
            recentApps.size
        )
        recentsScroll.visibility = if (hasRecents) View.VISIBLE else View.GONE
        recentsRow.visibility = if (hasRecents) View.VISIBLE else View.GONE
        recentsRow.bind(recentApps, favourites, cardWidthPx, onLaunch, rowToggleFavourite)

        val showWelcome = !hasFavourites && !hasRecents
        welcomeCard.visibility = if (showWelcome) View.VISIBLE else View.GONE
        viewAllButton.visibility = if (showWelcome) View.GONE else View.VISIBLE

        firstVisibleRowScroll = when {
            hasFavourites -> favouritesScroll
            hasGames -> gamesScroll
            hasRecents -> recentsScroll
            else -> null
        }

        val summary = ProtectionSummaryPolicy.summarize(snapshot)
        val tone = when (summary.tone) {
            ProtectionTone.SUCCESS -> NyotaTone.SUCCESS
            ProtectionTone.WARNING -> NyotaTone.WARNING
            ProtectionTone.ERROR -> NyotaTone.ERROR
            ProtectionTone.NEUTRAL -> NyotaTone.NEUTRAL
        }
        protectionStatus.set(summary.title, tone, pill = false, showIcon = false)
        NyotaTheme.styleText(
            protectionStatus,
            NyotaTheme.Type.CARD_TITLE,
            tone.colorRes()
        )
        val toneColor = NyotaTheme.color(context, tone.colorRes())
        protectionIcon.setImageResource(
            if (tone == NyotaTone.SUCCESS) R.drawable.ic_shield_check else R.drawable.ic_shield_alert
        )
        protectionIcon.setColorFilter(toneColor)
        protectionSummary.text = summary.detail
        protectionStrip.visibility =
            if (ProtectionSummaryPolicy.isDnsFilteringActive(snapshot)) View.GONE
            else View.VISIBLE
        scrollView.post { updateKeyHint(focusedCard) }
    }

    private fun sectionHeader(title: String): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(48), 0, dp(48), 0)
            addView(TextView(context).apply {
                text = title
                NyotaTheme.styleText(this, NyotaTheme.Type.SECTION, R.color.nyota_text_primary)
                includeFontPadding = false
            })
        }

    private fun countView(): TextView = TextView(context).apply {
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_muted)
        includeFontPadding = false
        setPadding(dp(10), 0, 0, 0)
    }

    private fun rowScroll(row: AppTileRow): TvRowScrollView {
        val scroll = TvRowScrollView(context).apply {
            addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }
        val section = sectionForRow(row)
        row.onDpadUp = { navigateVertically(section, -1) }
        row.onDpadDown = { navigateVertically(section, 1) }
        row.onCardFocused = { card ->
            scroll.smoothScrollToCard(card)
            ensureRowComfortable(row, scroll, card)
            focusedCard = card
            lastFocusedCard[row.id] = card.tag as? String
            updateKeyHint(focusedCard)
            idleHandler.removeCallbacks(idleReTeach)
            idleHandler.postDelayed(idleReTeach, IDLE_RE_TEACH_MS)
            scrollView.post { updateKeyHint(focusedCard) }
        }
        row.onCardBlurred = { card ->
            if (focusedCard === card) focusedCard = null
            idleHandler.removeCallbacks(idleReTeach)
            scrollView.post { updateKeyHint(focusedCard) }
        }
        return scroll
    }

    private fun ensureRowComfortable(row: AppTileRow, scroll: TvRowScrollView, card: AppCardView) {
        scroll.post {
            val viewportHeight = scrollView.height
            if (viewportHeight <= 0) return@post
            val header = when (row.id) {
                R.id.home_favourites_grid -> favouritesHeader
                R.id.home_games_grid -> gamesHeader
                else -> recentsHeader
            }
            val headerTop = header.top
            val cardTop = scroll.top + row.top + card.top
            val cardBottom = cardTop + card.height
            val scrollY = scrollView.scrollY
            val comfortable = headerTop >= scrollY &&
                headerTop <= scrollY + viewportHeight / 2 &&
                cardBottom <= scrollY + viewportHeight - dp(16)
            if (comfortable) return@post
            val target = if (scroll === firstVisibleRowScroll) {
                0
            } else {
                (headerTop - viewportHeight / 4).coerceAtLeast(0)
            }
            val maxScroll = (content.height - viewportHeight).coerceAtLeast(0)
            val clamped = target.coerceIn(0, maxScroll)
            if (clamped != scrollY) scrollView.smoothScrollTo(0, clamped)
        }
    }

    private fun updateKeyHint(card: AppCardView?) {
        val show = card != null && !hintSuppressedUntilIdle && !keyHintOverlaps(card)
        keyHint.setVisible(show)
    }

    override fun onDetachedFromWindow() {
        idleHandler.removeCallbacks(idleReTeach)
        super.onDetachedFromWindow()
    }

    private fun keyHintOverlaps(card: AppCardView): Boolean {
        if (keyHint.width == 0 || keyHint.height == 0 ||
            card.width == 0 || card.height == 0
        ) {
            return false
        }
        val cardLocation = IntArray(2)
        val hintLocation = IntArray(2)
        card.getLocationInWindow(cardLocation)
        keyHint.getLocationInWindow(hintLocation)
        val margin = dp(8)
        val cardRect = Rect(
            cardLocation[0] - margin,
            cardLocation[1] - margin,
            cardLocation[0] + card.width + margin,
            cardLocation[1] + card.height + margin
        )
        val hintRect = Rect(
            hintLocation[0],
            hintLocation[1],
            hintLocation[0] + keyHint.width,
            hintLocation[1] + keyHint.height
        )
        return Rect.intersects(cardRect, hintRect)
    }

    private fun headerParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(18) }

    private fun rowParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun stripParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply {
        topMargin = dp(18)
        marginStart = dp(48)
        marginEnd = dp(48)
    }

    private fun buttonParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply {
        topMargin = dp(10)
        marginStart = dp(48)
    }

    private fun welcomeParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply {
        topMargin = dp(4)
        marginStart = dp(48)
        marginEnd = dp(48)
    }

    private fun wrapParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private enum class HomeSection { WELCOME, FAVOURITES, GAMES, PROTECTION, RECENTS, BROWSE_ALL }

    private fun sectionForRow(row: AppTileRow): HomeSection = when (row.id) {
        R.id.home_favourites_grid -> HomeSection.FAVOURITES
        R.id.home_games_grid -> HomeSection.GAMES
        else -> HomeSection.RECENTS
    }

    private fun installVerticalNavigation(view: View, section: HomeSection) {
        view.setOnKeyListener { _, keyCode, event ->
            val isVertical = keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP ||
                keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
            if (!isVertical) return@setOnKeyListener false
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                navigateVertically(
                    section,
                    if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1
                )
            }
            event.action == android.view.KeyEvent.ACTION_DOWN ||
                event.action == android.view.KeyEvent.ACTION_UP
        }
    }

    private fun navigateVertically(from: HomeSection, direction: Int) {
        val sections = SECTION_ORDER.filter { isSectionVisible(it) }
        val index = sections.indexOf(from)
        if (index < 0) return
        val targetIndex = index + direction
        if (targetIndex < 0) {
            onRequestTopBarFocus?.invoke()
            return
        }
        if (targetIndex >= sections.size) return
        focusSection(sections[targetIndex])
    }

    private fun isSectionVisible(section: HomeSection): Boolean = when (section) {
        HomeSection.WELCOME -> welcomeCard.visibility == View.VISIBLE
        HomeSection.FAVOURITES -> favouritesScroll.visibility == View.VISIBLE
        HomeSection.GAMES -> gamesScroll.visibility == View.VISIBLE
        HomeSection.PROTECTION -> protectionStrip.visibility == View.VISIBLE
        HomeSection.RECENTS -> recentsScroll.visibility == View.VISIBLE
        HomeSection.BROWSE_ALL -> viewAllButton.visibility == View.VISIBLE
    }

    private fun focusSection(section: HomeSection): Boolean = when (section) {
        HomeSection.WELCOME ->
            welcomeCard.findViewById<View>(R.id.home_empty_browse)?.requestFocus() ?: false
        HomeSection.FAVOURITES -> focusRowCard(favouritesRow)
        HomeSection.GAMES -> focusRowCard(gamesRow)
        HomeSection.PROTECTION -> protectionButton.requestFocus()
        HomeSection.RECENTS -> focusRowCard(recentsRow)
        HomeSection.BROWSE_ALL -> viewAllButton.requestFocus()
    }

    private fun focusRowCard(row: AppTileRow): Boolean {
        if (row.childCount == 0) return false
        val remembered = lastFocusedCard[row.id]
        val target = (0 until row.childCount)
            .map { row.getChildAt(it) }
            .firstOrNull { remembered != null && it.tag == remembered }
            ?: row.getChildAt(0)
        return target.requestFocus()
    }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)

    private companion object {
        const val IDLE_RE_TEACH_MS = 3_000L
        val SECTION_ORDER = listOf(
            HomeSection.WELCOME,
            HomeSection.FAVOURITES,
            HomeSection.GAMES,
            HomeSection.PROTECTION,
            HomeSection.RECENTS,
            HomeSection.BROWSE_ALL
        )
    }
}
