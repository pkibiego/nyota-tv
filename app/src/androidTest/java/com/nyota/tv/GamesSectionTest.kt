package com.nyota.tv

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.widget.GridLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nyota.tv.data.AppRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Games row must mirror package-manager reality on whatever TV the app runs on: every
 * launchable app flagged as a game (`appCategory=game` or legacy `android:isGame`) appears
 * exactly once, and nothing else does. The expectation is derived from PackageManager
 * directly so the test cannot agree with a bug in AppRepository.
 */
@RunWith(AndroidJUnit4::class)
class GamesSectionTest {

    @Test
    fun gamesRowMatchesThePackageManager() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val expected = expectedGames(activity.packageManager, activity.packageName)
                val grid = activity.findViewById<GridLayout>(R.id.home_games_grid)
                assertNotNull("home must have a games grid", grid)

                val listed = (0 until grid.childCount).map { grid.getChildAt(it).tag as String }
                println("DIAG expected=${expected.sorted()}")
                println("DIAG listed=${listed.sorted()}")

                assertEquals(
                    "games row must list exactly the games the package manager reports",
                    expected.sorted(),
                    listed.sorted()
                )
                assertEquals(
                    "games row must not contain duplicates",
                    listed.size,
                    listed.toSet().size
                )
                assertEquals(
                    "games row visibility follows the row content",
                    if (listed.isEmpty()) View.GONE else View.VISIBLE,
                    grid.visibility
                )
            }
        }
    }

    @Test
    fun repositoryFlagsExactlyTheGamesThePlatformDeclares() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val repositoryGames = AppRepository(context)
            .getLaunchableApps()
            .filter { it.isGame }
            .map { it.packageName }
            .toSet()
        val platformGames = expectedGames(context.packageManager, context.packageName)

        platformGames.forEach { packageName ->
            println(
                "DIAG $packageName category=" +
                    context.packageManager.getApplicationInfo(packageName, 0).let {
                        "${it.category} isGameFlag=${(it.flags and ApplicationInfo.FLAG_IS_GAME) != 0}"
                    }
            )
        }
        assertEquals(
            "discovery must flag every platform game",
            platformGames.sorted(),
            repositoryGames.sorted()
        )
    }

    @Suppress("DEPRECATION")
    private fun expectedGames(
        packageManager: PackageManager,
        selfPackage: String
    ): Set<String> {
        val games = mutableSetOf<String>()
        listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER).forEach { category ->
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                packageManager.queryIntentActivities(intent, 0)
            }
            resolved.forEach { resolveInfo ->
                val activityInfo = resolveInfo.activityInfo ?: return@forEach
                val application = activityInfo.applicationInfo ?: return@forEach
                if (activityInfo.packageName == selfPackage) return@forEach
                val isGame = application.category == ApplicationInfo.CATEGORY_GAME ||
                    (application.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                if (isGame) games += activityInfo.packageName
            }
        }
        return games
    }
}
