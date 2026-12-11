package com.nyota.tv.ui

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
}
