package com.nyota.tv

import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.GridLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AllAppsScreenTest {

    @Test
    fun filtersSortsAndSearchesTheGrid() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_all_apps).performClick()

                val grid = activity.findViewById<GridLayout>(R.id.all_apps_grid)
                val count = activity.findViewById<TextView>(R.id.all_apps_count)
                val search = activity.findViewById<EditText>(R.id.search_field)
                val sort = activity.findViewById<View>(R.id.sort_button)
                val empty = activity.findViewById<View>(R.id.all_apps_empty)

                assertTrue("grid should contain apps", grid.childCount > 0)
                assertTrue(count.text.toString().endsWith("apps"))

                assertEquals("A–Z", (sort as TextView).text.toString())
                sort.performClick()
                assertEquals("Z–A", sort.text.toString())
                sort.performClick()
                assertEquals("A–Z", sort.text.toString())

                search.setText("zzzz-no-match")
                assertEquals(View.VISIBLE, empty.visibility)
                assertTrue(count.text.toString().startsWith("0 of"))

                search.setText("")
                assertEquals(View.GONE, empty.visibility)
                assertTrue(grid.childCount > 0)

                activity.findViewById<View>(R.id.filter_favourites).performClick()
                assertTrue(count.text.toString().endsWith("apps"))
                activity.findViewById<View>(R.id.filter_all).performClick()
                assertTrue(grid.childCount > 0)
            }
        }
    }

    @Test
    fun gridHasVisibleWidthAfterSelection() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_all_apps).performClick()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            Thread.sleep(300)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val grid = activity.findViewById<GridLayout>(R.id.all_apps_grid)
                assertTrue("grid must have a non-zero width", grid.width > 0)
                assertTrue("grid must be visible", grid.isShown)
            }
        }
    }

    /**
     * Regression: the search field used to pop the IME on focus and swallow DPAD_DOWN, so
     * the only way to reach the grid was to dismiss the keyboard with BACK.
     */
    @Test
    fun dpadDownLeavesTheSearchFieldForTheGrid() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_all_apps).performClick()
            }
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.search_field).requestFocus()
            }
            instrumentation.waitForIdleSync()

            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                val focused = activity.currentFocus
                assertNotNull("focus must move somewhere", focused)
                assertNotEquals(
                    "DPAD_DOWN must leave the search field",
                    R.id.search_field,
                    focused?.id
                )
                assertTrue(
                    "focus must land inside the app grid",
                    isInside(focused, activity.findViewById<View>(R.id.all_apps_grid))
                )
            }
        }
    }

    @Test
    fun dpadUpFromTheFirstRowReturnsToTheSearchField() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_all_apps).performClick()
            }
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                activity.findViewById<GridLayout>(R.id.all_apps_grid)
                    .getChildAt(0)
                    .requestFocus()
            }
            instrumentation.waitForIdleSync()

            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_UP)
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                assertEquals(
                    "DPAD_UP from the first row must return to the search field",
                    R.id.search_field,
                    activity.currentFocus?.id
                )
            }
        }
    }


    @Test
    fun dpadDownFromFiltersLandsOnSearchBeforeTheGrid() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_all_apps).performClick()
            }
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                assertTrue(
                    "focus starts on the active filter",
                    activity.findViewById<View>(R.id.filter_all).requestFocus()
                )
            }
            instrumentation.waitForIdleSync()

            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            instrumentation.waitForIdleSync()

            scenario.onActivity { activity ->
                assertEquals(
                    "Down from the filters must land on Search, not skip it for the grid",
                    R.id.search_field,
                    activity.currentFocus?.id
                )
            }

            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                assertTrue(
                    "Down from Search must drop into the app grid",
                    isInside(
                        activity.currentFocus,
                        activity.findViewById<View>(R.id.all_apps_grid)
                    )
                )
            }
        }
    }

    private fun isInside(child: View?, ancestor: View): Boolean {
        var current: View? = child
        while (current != null) {
            if (current === ancestor) return true
            current = current.parent as? View
        }
        return false
    }
}
