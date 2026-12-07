package com.nyota.tv

import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @Test
    fun shellShowsHomeStatusAndNavigation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(R.id.nav_home))
                assertNotNull(activity.findViewById<View>(R.id.nav_all_apps))
                assertNotNull(activity.findViewById<View>(R.id.nav_protection))
                assertNotNull(activity.findViewById<View>(R.id.nav_quick_settings))
                assertNotNull(activity.findViewById<View>(R.id.nav_system_settings))

                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))
                assertNotNull(activity.findViewById<View>(R.id.home_protection_button))
                assertTrue(
                    activity.findViewById<TextView>(R.id.status_clock).text.isNotBlank()
                )
                assertTrue(
                    activity.findViewById<TextView>(R.id.status_protection)
                        .text.toString().contains("Not configured")
                )
                assertTrue(
                    activity.findViewById<GridLayout>(R.id.home_apps_grid).childCount > 0
                )
            }
        }
    }
}
