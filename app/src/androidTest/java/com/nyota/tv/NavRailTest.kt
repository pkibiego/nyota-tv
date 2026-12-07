package com.nyota.tv

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavRailTest {

    @Test
    fun railSelectsRealSectionsAndBackReturnsHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<FrameLayout>(R.id.section_content))
                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))

                activity.findViewById<View>(R.id.nav_all_apps).performClick()
                assertNotNull(activity.findViewById<View>(R.id.all_apps_grid))

                activity.findViewById<View>(R.id.nav_protection).performClick()
                assertNotNull(activity.findViewById<View>(R.id.protection_tunnel_status))

                activity.findViewById<View>(R.id.nav_quick_settings).performClick()
                assertNotNull(activity.findViewById<View>(R.id.quick_wifi))

                activity.findViewById<View>(R.id.nav_system_settings).performClick()
                assertNotNull(activity.findViewById<View>(R.id.system_network))

                val chip = activity.findViewById<TextView>(R.id.status_protection)
                assertTrue(chip.text.toString().contains("Not configured"))

                activity.onBackPressed()
                assertNotNull(
                    "Back from a non-Home section must attach Home",
                    activity.findViewById<View>(R.id.home_apps_grid)
                )
            }
        }
    }
}
