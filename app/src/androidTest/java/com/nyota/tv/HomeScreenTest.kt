package com.nyota.tv

import android.content.pm.ApplicationInfo
import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @Test
    fun homeShowsProtectionSummaryAndAppPreview() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))
                assertNotNull(activity.findViewById<View>(R.id.home_protection_button))

                val status = activity.findViewById<TextView>(R.id.home_protection_status)
                assertTrue(status.text.toString().contains("DNS protection is off"))
                assertNotNull(activity.findViewById<View>(R.id.home_recents_hint))
                // Nothing is connected on a test TV, so the card must stay visible.
                assertTrue(
                    "protection card is only hidden while DNS filtering is live",
                    activity.findViewById<View>(R.id.home_protection_card).isShown
                )
            }
        }
    }

    @Test
    fun gamesSectionListsOnlyGamePackages() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val grid = activity.findViewById<GridLayout>(R.id.home_games_grid)
                assertNotNull("home must have a games section", grid)
                val packageManager = activity.packageManager
                for (index in 0 until grid.childCount) {
                    val packageName = grid.getChildAt(index).tag as String
                    val info = packageManager.getApplicationInfo(packageName, 0)
                    assertEquals(
                        "$packageName is listed under Games but is not a game",
                        ApplicationInfo.CATEGORY_GAME,
                        info.category
                    )
                }
            }
        }
    }
}
