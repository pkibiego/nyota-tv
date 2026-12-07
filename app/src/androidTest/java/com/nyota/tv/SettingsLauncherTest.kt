package com.nyota.tv

import android.provider.Settings
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.system.SettingsLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsLauncherTest {

    @Test
    fun destinationsAndShortcutTilesExist() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val launcher = SettingsLauncher(activity)
                listOf(
                    Settings.ACTION_WIFI_SETTINGS,
                    Settings.ACTION_BLUETOOTH_SETTINGS,
                    Settings.ACTION_DISPLAY_SETTINGS,
                    Settings.ACTION_SOUND_SETTINGS,
                    Settings.ACTION_APPLICATION_SETTINGS,
                    Settings.ACTION_WIRELESS_SETTINGS,
                    Settings.ACTION_DATE_SETTINGS,
                    Settings.ACTION_ACCESSIBILITY_SETTINGS,
                    Settings.ACTION_DEVICE_INFO_SETTINGS
                ).forEach { action ->
                    assertEquals(action, launcher.destinationFor(action).action)
                }

                activity.findViewById<View>(R.id.nav_quick_settings).performClick()
                listOf(
                    R.id.quick_wifi,
                    R.id.quick_bluetooth,
                    R.id.quick_display,
                    R.id.quick_sound,
                    R.id.quick_apps
                ).forEach { assertNotNull(activity.findViewById<View>(it)) }

                activity.findViewById<View>(R.id.nav_system_settings).performClick()
                listOf(
                    R.id.system_network,
                    R.id.system_date,
                    R.id.system_accessibility,
                    R.id.system_about
                ).forEach { assertNotNull(activity.findViewById<View>(it)) }
            }
        }
    }
}
