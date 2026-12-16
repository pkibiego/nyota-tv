package com.nyota.tv

import android.content.pm.ApplicationInfo
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.data.AppRepository
import com.nyota.tv.data.FavoritesStore
import com.nyota.tv.ui.AppCardView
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
                val grid = activity.findViewById<ViewGroup>(R.id.home_games_grid)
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

    @Test
    fun homeRowsUseAppCardChildrenWithPackageTags() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val favouritePackages = FavoritesStore(activity).getFavorites()
                listOf(
                    R.id.home_favourites_grid,
                    R.id.home_games_grid,
                    R.id.home_apps_grid
                ).forEach { rowId ->
                    val row = activity.findViewById<ViewGroup>(rowId)
                    assertNotNull("row $rowId must exist", row)
                    for (index in 0 until row.childCount) {
                        val child = row.getChildAt(index)
                        assertTrue("row children must be app cards", child is AppCardView)
                        val pkg = child.tag as? String
                        assertNotNull("each card must carry its package tag", pkg)
                        if (pkg != null) {
                            val description = child.contentDescription?.toString().orEmpty()
                            val expectedFavourite = pkg in favouritePackages
                            assertEquals(
                                "favourite wording must match the store for $pkg",
                                expectedFavourite,
                                description.contains(", favourite.")
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun homeFavouritesComeFromRepositoryApps() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val known = AppRepository(activity).getLaunchableApps()
                    .map { it.packageName }
                    .toSet()
                val row = activity.findViewById<ViewGroup>(R.id.home_favourites_grid)
                for (index in 0 until row.childCount) {
                    assertTrue(
                        "favourite row must contain installed apps",
                        (row.getChildAt(index).tag as String) in known
                    )
                }
            }
        }
    }
}
