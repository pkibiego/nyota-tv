package com.nyota.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherLayoutTest {

    @Test
    fun columnsUseContentWidthBreakpoints() {
        assertEquals(3, LauncherLayout.columnsFor(480))
        assertEquals(3, LauncherLayout.columnsFor(699))
        assertEquals(5, LauncherLayout.columnsFor(700))
        assertEquals(5, LauncherLayout.columnsFor(1599))
        assertEquals(7, LauncherLayout.columnsFor(1600))
    }

    @Test
    fun screenColumnsMatchCommonTvWidths() {
        assertEquals(3, LauncherLayout.columnsForScreen(640))
        assertEquals(5, LauncherLayout.columnsForScreen(960))
        assertEquals(7, LauncherLayout.columnsForScreen(1920))
    }

    @Test
    fun contentWidthOnlySubtractsSectionPadding() {
        // No rail: full screen minus 32dp padding on each side, at density 2.
        assertEquals(1792, LauncherLayout.contentWidthPx(1920, 960, 2f))
        assertEquals(1792, LauncherLayout.contentWidthPx(1920, 1920, 2f))
    }

    @Test
    fun tileWidthRemovesMarginsAndNeverGoesBelowOne() {
        assertEquals(318, LauncherLayout.tileWidthPx(1792, 5, 20))
        assertEquals(1, LauncherLayout.tileWidthPx(10, 5, 20))
    }
}
