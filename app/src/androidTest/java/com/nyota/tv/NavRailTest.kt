package com.nyota.tv

import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The left rail is gone: navigation now lives in the top bar ("Other apps" + a gear that
 * opens the settings hub). This covers the replacement of the old rail test.
 */
@RunWith(AndroidJUnit4::class)
class ShellNavigationTest {

    @Test
    fun topBarNavigatesAndGearOpensSettingsHub() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val content = activity.findViewById<View>(R.id.section_content)
                assertNotNull(content)
                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))

                // No rail any more.
                assertNull("left rail must be gone", activity.findViewById<View>(R.id.nav_home))
                assertNull(activity.findViewById<View>(R.id.nav_protection))

                // The content host spans the whole screen instead of leaving rail width.
                assertEquals(
                    activity.window.decorView.width,
                    content.width
                )

                assertNotNull("Other apps entry", activity.findViewById<View>(R.id.nav_all_apps))
                assertNotNull("gear entry", activity.findViewById<View>(R.id.nav_settings))

                activity.findViewById<View>(R.id.nav_all_apps).performClick()
                assertNotNull(activity.findViewById<View>(R.id.all_apps_grid))

                activity.findViewById<View>(R.id.nav_settings).performClick()
                assertNotNull(
                    "gear must open the settings hub",
                    activity.findViewById<View>(R.id.settings_hub_protection)
                )

                activity.findViewById<View>(R.id.settings_hub_quick_settings).performClick()
                assertNotNull(activity.findViewById<View>(R.id.quick_wifi))

                activity.findViewById<View>(R.id.nav_settings).performClick()
                activity.findViewById<View>(R.id.settings_hub_system_settings).performClick()
                assertNotNull(activity.findViewById<View>(R.id.system_date))

                activity.findViewById<View>(R.id.nav_settings).performClick()
                activity.findViewById<View>(R.id.settings_hub_protection).performClick()
                assertNotNull(activity.findViewById<View>(R.id.protection_tunnel_status))

                val chip = activity.findViewById<TextView>(R.id.status_protection)
                assertTrue(chip.text.toString().contains("Off"))

                activity.onBackPressed()
                assertTrue(
                    "Back from Protection must return to the Settings hub",
                    activity.findViewById<View>(R.id.settings_hub_protection).isShown
                )
                activity.onBackPressed()
                assertTrue(
                    "Back from Settings returns to the section it was opened from",
                    activity.findViewById<View>(R.id.all_apps_grid).isShown
                )
            }
        }
    }
}
