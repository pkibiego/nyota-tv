package com.nyota.tv.ui

import kotlin.math.ceil

/**
 * Content geometry for the launcher. The left rail is gone, so the content area is the
 * full screen width and only the section padding is subtracted.
 */
object LauncherLayout {

    fun columnsFor(contentWidthDp: Int): Int = when {
        contentWidthDp >= 1600 -> 7
        contentWidthDp >= 700 -> 5
        else -> 3
    }

    fun columnsForScreen(screenWidthDp: Int): Int = columnsFor(screenWidthDp)

    fun contentWidthPx(
        screenWidthPx: Int,
        screenWidthDp: Int,
        density: Float,
        horizontalPaddingDp: Int = 32
    ): Int {
        val paddingPx = (horizontalPaddingDp * 2 * density).toInt()
        return (screenWidthPx - paddingPx).coerceAtLeast(1)
    }

    fun tileWidthPx(contentWidthPx: Int, columns: Int, tileMarginPx: Int): Int =
        ((contentWidthPx - tileMarginPx * 2 * columns) / columns).coerceAtLeast(1)

    /**
     * How many 16:9 cards should be visible across a Home row. The half card signals that
     * the row scrolls horizontally.
     */
    fun visibleCardsFor(screenWidthDp: Int): Float = when {
        screenWidthDp < 600 -> 3.5f
        screenWidthDp < 900 -> 4.5f
        else -> 5.5f
    }

    fun homeRowCardWidthPx(
        contentWidthPx: Int,
        startInsetPx: Int,
        gapPx: Int,
        visibleCards: Float
    ): Int {
        val cards = visibleCards.coerceAtLeast(0.1f)
        val gaps = gapPx * (ceil(cards).toInt() - 1).coerceAtLeast(0)
        return ((contentWidthPx - startInsetPx - gaps) / cards).toInt().coerceAtLeast(1)
    }

    fun homeRowCardHeightPx(cardWidthPx: Int): Int =
        ((cardWidthPx * 9) / 16).coerceAtLeast(1)
}
