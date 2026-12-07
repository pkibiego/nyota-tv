package com.nyota.tv.applist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppListStateTest {

    private data class TestApp(val packageName: String, val label: String)

    private val apps = listOf(
        TestApp("com.zeta", "Zeta"),
        TestApp("com.alpha", "alpha"),
        TestApp("com.beta", "Beta")
    )
    private val favourites = setOf("com.beta")

    private fun AppListState.resolve() =
        apply(apps, favourites, { it.packageName }, { it.label })

    @Test
    fun allFilterSortsByLabelCaseInsensitively() {
        val result = AppListState(filter = AppFilter.ALL, sort = AppSort.AZ).resolve()
        assertEquals(listOf("alpha", "Beta", "Zeta"), result.map { it.label })
    }

    @Test
    fun favouritesFilterKeepsOnlyFavourites() {
        val result = AppListState(filter = AppFilter.FAVOURITES).resolve()
        assertEquals(listOf("Beta"), result.map { it.label })
    }

    @Test
    fun otherFilterExcludesFavourites() {
        val result = AppListState(filter = AppFilter.OTHER).resolve()
        assertEquals(listOf("alpha", "Zeta"), result.map { it.label })
    }

    @Test
    fun zaSortReversesLabelOrder() {
        val result = AppListState(sort = AppSort.ZA).resolve()
        assertEquals(listOf("Zeta", "Beta", "alpha"), result.map { it.label })
    }

    @Test
    fun queryMatchesLabelAndPackageIgnoringCase() {
        assertEquals(listOf("alpha"), AppListState(query = "ALP").resolve().map { it.label })
        assertEquals(listOf("Zeta"), AppListState(query = "com.ze").resolve().map { it.label })
    }

    @Test
    fun queryIsTrimmedAndCombinesWithFilter() {
        val result = AppListState(filter = AppFilter.OTHER, query = "  a  ").resolve()
        assertEquals(listOf("alpha", "Zeta"), result.map { it.label })
    }

    @Test
    fun sortTogglesBetweenBothDirections() {
        assertEquals(AppSort.ZA, AppSort.AZ.toggled())
        assertEquals(AppSort.AZ, AppSort.ZA.toggled())
    }

    @Test
    fun unmatchedQueryReturnsEmptyList() {
        assertTrue(AppListState(query = "no-such-app").resolve().isEmpty())
    }
}
