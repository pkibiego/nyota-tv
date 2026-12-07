package com.nyota.tv.ui

object LauncherLayout {

    fun railWidthDp(screenWidthDp: Int): Int = when {
        screenWidthDp >= 1400 -> 220
        screenWidthDp < 700 -> 160
        else -> 180
    }

    fun contentWidthDp(screenWidthDp: Int): Int =
        (screenWidthDp - railWidthDp(screenWidthDp)).coerceAtLeast(0)

    fun columnsFor(contentWidthDp: Int): Int = when {
        contentWidthDp >= 1400 -> 7
        contentWidthDp >= 700 -> 5
        else -> 3
    }

    fun columnsForScreen(screenWidthDp: Int): Int =
        columnsFor(contentWidthDp(screenWidthDp))

    fun contentWidthPx(
        screenWidthPx: Int,
        screenWidthDp: Int,
        density: Float,
        horizontalPaddingDp: Int = 32
    ): Int {
        val railPx = (railWidthDp(screenWidthDp) * density).toInt()
        val paddingPx = (horizontalPaddingDp * 2 * density).toInt()
        return (screenWidthPx - railPx - paddingPx).coerceAtLeast(1)
    }

    fun tileWidthPx(contentWidthPx: Int, columns: Int, tileMarginPx: Int): Int =
        ((contentWidthPx - tileMarginPx * 2 * columns) / columns).coerceAtLeast(1)
}
