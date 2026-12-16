package com.nyota.tv

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.system.SettingsLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsLauncherTest {

    @Test
    fun destinationsAndShortcutTilesExist() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val launcher = SettingsLauncher(activity)

                val wifi = launcher.destinationFor(Settings.ACTION_WIFI_SETTINGS)
                assertNotNull("Wi-Fi settings must resolve to a system activity", wifi)
                assertEquals(Settings.ACTION_WIFI_SETTINGS, wifi!!.action)
                assertTrustedSystemActivity(activity, wifi)

                val screenSaver = launcher.destinationFor(Settings.ACTION_DREAM_SETTINGS)
                assertNotNull("Screen saver settings must resolve on TV firmware", screenSaver)
                assertEquals(Settings.ACTION_DREAM_SETTINGS, screenSaver!!.action)
                assertTrustedSystemActivity(activity, screenSaver)

                listOf(
                    Settings.ACTION_BLUETOOTH_SETTINGS,
                    Settings.ACTION_DISPLAY_SETTINGS,
                    Settings.ACTION_SOUND_SETTINGS,
                    Settings.ACTION_APPLICATION_SETTINGS,
                    Settings.ACTION_WIRELESS_SETTINGS,
                    Settings.ACTION_DATE_SETTINGS,
                    Settings.ACTION_ACCESSIBILITY_SETTINGS,
                    Settings.ACTION_DEVICE_INFO_SETTINGS,
                    Settings.ACTION_SETTINGS
                ).forEach { action ->
                    launcher.destinationFor(action)?.let { intent ->
                        assertEquals(action, intent.action)
                        assertTrustedSystemActivity(activity, intent)
                    }
                }

                activity.findViewById<View>(R.id.nav_settings).performClick()
                activity.findViewById<View>(R.id.settings_hub_quick_settings).performClick()
                listOf(
                    R.id.quick_wifi,
                    R.id.quick_bluetooth,
                    R.id.quick_display,
                    R.id.quick_screensaver,
                    R.id.quick_sound,
                    R.id.quick_apps
                ).forEach { assertNotNull(activity.findViewById<View>(it)) }

                activity.findViewById<View>(R.id.nav_settings).performClick()
                activity.findViewById<View>(R.id.settings_hub_system_settings).performClick()
                listOf(
                    R.id.system_main_settings,
                    R.id.system_developer_options,
                    R.id.system_date,
                    R.id.system_accessibility,
                    R.id.system_about
                ).forEach { assertNotNull(activity.findViewById<View>(it)) }
            }
        }
    }

    private fun assertTrustedSystemActivity(activity: MainActivity, intent: Intent) {
        val component = intent.component
        assertNotNull("settings intent must be explicit", component)
        val info = activity.packageManager.getApplicationInfo(component!!.packageName, 0)
        val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        assertTrue(
            "settings intent must target a system app, not a third-party handler",
            info.flags and systemFlags != 0
        )
    }
}
