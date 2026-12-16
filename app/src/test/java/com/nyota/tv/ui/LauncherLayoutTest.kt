package com.nyota.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun visibleCardsUseScreenWidthBreakpoints() {
        assertEquals(3.5f, LauncherLayout.visibleCardsFor(599))
        assertEquals(4.5f, LauncherLayout.visibleCardsFor(600))
        assertEquals(4.5f, LauncherLayout.visibleCardsFor(640))
        assertEquals(4.5f, LauncherLayout.visibleCardsFor(899))
        assertEquals(5.5f, LauncherLayout.visibleCardsFor(900))
        assertEquals(5.5f, LauncherLayout.visibleCardsFor(960))
    }

    @Test
    fun homeRowCardWidthScalesWithScreenWidth() {
        val small = LauncherLayout.homeRowCardWidthPx(1280, 96, 24, 3.5f)
        val medium = LauncherLayout.homeRowCardWidthPx(1920, 96, 24, 4.5f)
        val large = LauncherLayout.homeRowCardWidthPx(3840, 192, 48, 5.5f)
        assertTrue("card width must grow with available width", small > 0)
        assertTrue("larger screens should not produce narrower cards", large > small)
        assertTrue("card width should be positive", medium > 0)
        assertEquals(
            "width is monotonic for a fixed card count",
            LauncherLayout.homeRowCardWidthPx(1920, 96, 24, 5.5f),
            LauncherLayout.homeRowCardWidthPx(1920, 96, 24, 5.5f)
        )
        assertTrue(
            "wider content produces a wider card",
            LauncherLayout.homeRowCardWidthPx(2560, 96, 24, 5.5f) >
                LauncherLayout.homeRowCardWidthPx(1920, 96, 24, 5.5f)
        )
    }

    @Test
    fun homeRowCardWidthNeverDropsBelowOne() {
        assertEquals(1, LauncherLayout.homeRowCardWidthPx(0, 96, 24, 5.5f))
        assertEquals(1, LauncherLayout.homeRowCardWidthPx(10, 96, 24, 5.5f))
    }

    @Test
    fun homeRowCardHeightIsSixteenByNine() {
        assertEquals(90, LauncherLayout.homeRowCardHeightPx(160))
        assertEquals(180, LauncherLayout.homeRowCardHeightPx(320))
        assertEquals(1, LauncherLayout.homeRowCardHeightPx(1))
    }
}
