package com.nyota.tv

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nyota.tv.data.AppRepository
import com.nyota.tv.data.FavoritesStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusNavigationTest {

    @Test
    fun dpadMovesFromTopBarIntoContent() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_all_apps).requestFocus()
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            sendKey(KeyEvent.KEYCODE_DPAD_DOWN)
            scenario.onActivity { activity ->
                val contentFocus = activity.currentFocus
                assertNotNull("Down must leave the top bar for the section", contentFocus)
                assertNotEquals(R.id.nav_all_apps, contentFocus?.id)
                assertNotEquals(R.id.nav_settings, contentFocus?.id)
            }
        }
    }


    @Test
    fun dpadRightAndLeftStayWithinTheFavouritesRow() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apps = AppRepository(context).getLaunchableApps()
        assumeTrue("need at least two apps to navigate a row", apps.size >= 2)
        val store = FavoritesStore(context)
        val original = store.getFavorites()
        val seeded = apps.take(3).map { it.packageName }.toSet()
        seeded.forEach { if (it !in original) store.toggle(it) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                var firstTag: String? = null
                scenario.onActivity { activity ->
                    val row = activity.findViewById<ViewGroup>(R.id.home_favourites_grid)
                    instrumentation.waitForIdleSync()
                    val first = row.getChildAt(0)
                    firstTag = first.tag as String
                    first.requestFocus()
                }
                instrumentation.waitForIdleSync()
                sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val row = activity.findViewById<ViewGroup>(R.id.home_favourites_grid)
                    val focused = activity.currentFocus
                    assertNotNull("RIGHT must move focus to a card", focused)
                    assertTrue("RIGHT must stay inside the row", isInside(focused, row))
                    assertNotEquals("RIGHT must move off the first card", firstTag, focused?.tag)
                }
                sendKey(KeyEvent.KEYCODE_DPAD_LEFT)
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val row = activity.findViewById<ViewGroup>(R.id.home_favourites_grid)
                    val focused = activity.currentFocus
                    assertEquals("LEFT must return to the first card", firstTag, focused?.tag)
                    assertTrue(isInside(focused, row))
                }
                sendKey(KeyEvent.KEYCODE_DPAD_LEFT)
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val row = activity.findViewById<ViewGroup>(R.id.home_favourites_grid)
                    val focused = activity.currentFocus
                    assertTrue(
                        "LEFT on the first card must not leave the row",
                        isInside(focused, row)
                    )
                    assertEquals(firstTag, focused?.tag)
                }
            }
        } finally {
            val current = store.getFavorites().toMutableSet()
            seeded.forEach { if (it in current && it !in original) store.toggle(it) }
        }
    }

    @Test
    fun dpadUpFromTheFirstRowReachesTheTopBar() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apps = AppRepository(context).getLaunchableApps()
        assumeTrue("need an app to focus on Home", apps.isNotEmpty())
        val store = FavoritesStore(context)
        val original = store.getFavorites()
        val pkg = apps.first().packageName
        if (pkg !in original) store.toggle(pkg)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                scenario.onActivity { activity ->
                    val row = activity.findViewById<ViewGroup>(R.id.home_favourites_grid)
                    instrumentation.waitForIdleSync()
                    row.getChildAt(0).requestFocus()
                }
                instrumentation.waitForIdleSync()
                sendKey(KeyEvent.KEYCODE_DPAD_UP)
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val focused = activity.currentFocus
                    assertNotNull("UP from the first row must reach the top bar", focused)
                    assertTrue(
                        "UP from the first row must focus a top-bar entry",
                        focused?.id == R.id.nav_all_apps || focused?.id == R.id.nav_settings
                    )
                }
            }
        } finally {
            if (pkg !in original && pkg in store.getFavorites()) store.toggle(pkg)
        }
    }

    private fun isInside(child: View?, ancestor: ViewGroup): Boolean {
        var current: View? = child
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }

    private fun sendKey(keyCode: Int) {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
    }
}
