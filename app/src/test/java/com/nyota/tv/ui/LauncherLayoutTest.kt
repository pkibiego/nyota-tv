package com.nyota.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherLayoutTest {

    @Test
    fun railWidthUsesScreenWidthBreakpoints() {
        assertEquals(160, LauncherLayout.railWidthDp(640))
        assertEquals(180, LauncherLayout.railWidthDp(960))
        assertEquals(220, LauncherLayout.railWidthDp(1920))
    }

    @Test
    fun columnsUseContentWidthBreakpoints() {
        assertEquals(3, LauncherLayout.columnsFor(480))
        assertEquals(5, LauncherLayout.columnsFor(699))
        assertEquals(5, LauncherLayout.columnsFor(700))
        assertEquals(5, LauncherLayout.columnsFor(1399))
        assertEquals(7, LauncherLayout.columnsFor(1400))
    }

    @Test
    fun contentWidthSubtractsRail() {
        assertEquals(780, LauncherLayout.contentWidthDp(960))
        assertEquals(480, LauncherLayout.contentWidthDp(640))
        assertEquals(1700, LauncherLayout.contentWidthDp(1920))
    }

    @Test
    fun screenColumnsMatchCommonTvWidths() {
        assertEquals(3, LauncherLayout.columnsForScreen(640))
        assertEquals(5, LauncherLayout.columnsForScreen(960))
        assertEquals(7, LauncherLayout.columnsForScreen(1920))
    }

    @Test
    fun contentWidthPxSubtractsRailAndPadding() {
        assertEquals(1432, LauncherLayout.contentWidthPx(1920, 960, 2f))
    }

    @Test
    fun tileWidthRemovesMarginsAndNeverGoesBelowOne() {
        assertEquals(246, LauncherLayout.tileWidthPx(1432, 5, 20))
        assertEquals(1, LauncherLayout.tileWidthPx(10, 5, 20))
    }
}
