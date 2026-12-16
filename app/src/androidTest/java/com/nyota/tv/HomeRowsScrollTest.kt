package com.nyota.tv

import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nyota.tv.data.AppRepository
import com.nyota.tv.data.FavoritesStore
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeRowsScrollTest {

    @Test
    fun focusingTheLastCardKeepsItFullyOnScreen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apps = AppRepository(context).getLaunchableApps()
        assumeTrue("need at least two apps for a scrollable row", apps.size >= 2)
        val store = FavoritesStore(context)
        val original = store.getFavorites()
        val seeded = apps.take(8).map { it.packageName }.toSet()
        seeded.forEach { if (it !in original) store.toggle(it) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                instrumentation.waitForIdleSync()
                var rowId: Int = 0
                scenario.onActivity { activity ->
                    val row = activity.findViewById<ViewGroup>(R.id.home_favourites_grid)
                    assertNotNull(row)
                    assumeTrue("favourites row needs cards", row.childCount > 0)
                    row.getChildAt(row.childCount - 1).requestFocus()
                }
                instrumentation.waitForIdleSync()
                Thread.sleep(500)
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val row = activity.findViewById<ViewGroup>(R.id.home_favourites_grid)
                    val last = row.getChildAt(row.childCount - 1)
                    val scroll = row.parent as View
                    val location = IntArray(2)
                    last.getLocationInWindow(location)
                    val scrollLocation = IntArray(2)
                    scroll.getLocationInWindow(scrollLocation)
                    val scrollRight = scrollLocation[0] + scroll.width
                    assertTrue(
                        "focused last card must be fully on screen",
                        location[0] >= scrollLocation[0] &&
                            location[0] + last.width <= scrollRight
                    )
                }
            }
        } finally {
            val current = store.getFavorites().toMutableSet()
            seeded.forEach { if (it in current && it !in original) store.toggle(it) }
        }
    }

    @Test
    fun focusingACardInALowerRowKeepsItsHeadingOnScreen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apps = AppRepository(context).getLaunchableApps()
        assumeTrue("need at least one app", apps.isNotEmpty())
        val store = FavoritesStore(context)
        val original = store.getFavorites()
        val pkg = apps.first().packageName
        if (pkg !in original) store.toggle(pkg)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val rows = listOf(
                        R.id.home_favourites_grid,
                        R.id.home_games_grid,
                        R.id.home_apps_grid
                    ).mapNotNull { activity.findViewById<ViewGroup>(it) }
                        .filter { it.childCount > 0 && it.isShown }
                    assumeTrue("need a visible row", rows.isNotEmpty())
                    rows.last().getChildAt(0).requestFocus()
                }
                instrumentation.waitForIdleSync()
                Thread.sleep(500)
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val focused = activity.currentFocus
                    assertNotNull(focused)
                    val location = IntArray(2)
                    focused!!.getLocationInWindow(location)
                    val content = activity.findViewById<View>(R.id.section_content)
                    val contentLoc = IntArray(2)
                    content.getLocationInWindow(contentLoc)
                    assertTrue(
                        "focused card must stay inside the visible content area",
                        location[1] >= contentLoc[1] &&
                            location[1] + focused.height <= contentLoc[1] + content.height
                    )
                }
            }
        } finally {
            if (pkg !in original && pkg in store.getFavorites()) store.toggle(pkg)
        }
    }
}
