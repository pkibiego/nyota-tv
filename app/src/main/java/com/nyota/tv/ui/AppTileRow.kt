package com.nyota.tv.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.nyota.tv.data.AppInfo
import com.nyota.tv.ui.kit.NyotaTheme

/**
 * Horizontal row of [AppCardView]s. This is the ID-bearing view whose direct children are
 * the cards; each card's tag is its package name.
 */
class AppTileRow(context: Context) : LinearLayout(context) {

    var onCardFocused: ((AppCardView) -> Unit)? = null
    var onCardBlurred: ((AppCardView) -> Unit)? = null
    var onDpadUp: ((AppCardView) -> Unit)? = null
    var onDpadDown: ((AppCardView) -> Unit)? = null

    private val cards = mutableMapOf<String, AppCardView>()
    private val cardGapPx = NyotaTheme.dp(context, 12)
    private val startInsetPx = NyotaTheme.dp(context, 48)
    private val verticalPaddingPx = NyotaTheme.dp(context, 12)
    private var packages: List<String> = emptyList()

    init {
        orientation = HORIZONTAL
        gravity = Gravity.TOP
        clipChildren = false
        clipToPadding = false
        setPadding(startInsetPx, verticalPaddingPx, 0, verticalPaddingPx)
    }

    fun bind(
        apps: List<AppInfo>,
        favourites: Set<String>,
        cardWidthPx: Int,
        onLaunch: (AppInfo) -> Unit,
        onToggleFavourite: (AppInfo) -> Unit
    ) {
        val focusedPackage = (findFocus() as? View)?.tag as? String
        val newPackages = apps.map { it.packageName }
        if (newPackages != packages) {
            removeAllViews()
            cards.clear()
            apps.forEach { app ->
                val card = AppCardView(context)
                cards[app.packageName] = card
                addView(card)
            }
            packages = newPackages
        }
        apps.forEachIndexed { index, app ->
            val card = cards[app.packageName] ?: return@forEachIndexed
            val params = (card.layoutParams as? LayoutParams)
                ?: LayoutParams(cardWidthPx, LayoutParams.WRAP_CONTENT)
            params.width = cardWidthPx
            params.height = LayoutParams.WRAP_CONTENT
            params.rightMargin = cardGapPx
            card.layoutParams = params
            card.setCardWidthPx(cardWidthPx)
            card.blockDpadLeft = index == 0
            card.onLaunch = { onLaunch(app) }
            card.onToggleFavourite = { onToggleFavourite(app) }
            card.onFocusChanged = { focusedCard, hasFocus ->
                if (hasFocus) {
                    onCardFocused?.invoke(focusedCard)
                } else {
                    onCardBlurred?.invoke(focusedCard)
                }
            }
            card.onDpadUp = onDpadUp?.let { callback -> { callback(card) } }
            card.onDpadDown = onDpadDown?.let { callback -> { callback(card) } }
            card.bind(app, app.packageName in favourites)
        }
        if (focusedPackage != null) {
            post { cards[focusedPackage]?.requestFocus() }
        }
    }
}
