package com.nyota.tv

import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @Test
    fun shellShowsHomeStatusAndTopBarNavigation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(R.id.nav_all_apps))
                assertNotNull(activity.findViewById<View>(R.id.nav_settings))
                assertNull("rail removed", activity.findViewById<View>(R.id.nav_home))

                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))
                assertNotNull(activity.findViewById<View>(R.id.home_protection_button))
                assertTrue(
                    activity.findViewById<TextView>(R.id.status_clock).text.isNotBlank()
                )
                assertTrue(
                    activity.findViewById<TextView>(R.id.status_protection)
                        .text.toString().contains("Not configured")
                )
                assertNotNull(
                    activity.findViewById<View>(R.id.home_recents_hint)
                )
            }
        }
    }

    @Test
    fun homeIntentAlwaysReturnsToTheHomeSection() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val homeMarker = activity.findViewById<View>(R.id.home_view_all_apps)
                activity.findViewById<View>(R.id.nav_all_apps).performClick()
                assertTrue(activity.findViewById<View>(R.id.all_apps_grid).isShown)
                assertFalse(homeMarker.isShown)

                activity.handleHomeIntent()
                assertTrue(
                    "HOME from the app list must show the home section",
                    homeMarker.isShown
                )
                assertFalse(activity.findViewById<View>(R.id.all_apps_grid).isShown)

                // The pairing/protection page is where HOME did nothing before.
                activity.findViewById<View>(R.id.nav_settings).performClick()
                activity.findViewById<View>(R.id.settings_hub_protection).performClick()
                assertTrue(activity.findViewById<View>(R.id.protection_tunnel_status).isShown)

                activity.handleHomeIntent()
                assertTrue(
                    "HOME from the pairing page must show the home section",
                    homeMarker.isShown
                )
                assertFalse(activity.findViewById<View>(R.id.protection_tunnel_status).isShown)
            }
        }
    }
}
