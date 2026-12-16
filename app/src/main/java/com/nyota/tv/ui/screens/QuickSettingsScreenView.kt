package com.nyota.tv.ui.screens

import android.content.Context
import android.provider.Settings
import com.nyota.tv.R
import com.nyota.tv.system.SettingsLauncher

class QuickSettingsScreenView(
    context: Context,
    launcher: SettingsLauncher
) : SettingsShortcutScreenView(
    context,
    context.getString(R.string.settings_tv_shortcuts),
    listOf(
        SettingsShortcut(
            R.id.quick_wifi,
            context.getString(R.string.settings_wifi),
            context.getString(R.string.settings_wifi_desc),
            Settings.ACTION_WIFI_SETTINGS,
            R.drawable.ic_wifi
        ),
        SettingsShortcut(
            R.id.quick_bluetooth,
            context.getString(R.string.settings_bluetooth),
            context.getString(R.string.settings_bluetooth_desc),
            Settings.ACTION_BLUETOOTH_SETTINGS,
            R.drawable.ic_bluetooth
        ),
        SettingsShortcut(
            R.id.quick_display,
            context.getString(R.string.settings_display),
            context.getString(R.string.settings_display_desc),
            Settings.ACTION_DISPLAY_SETTINGS,
            R.drawable.ic_display
        ),
        SettingsShortcut(
            R.id.quick_screensaver,
            context.getString(R.string.settings_screensaver),
            context.getString(R.string.settings_screensaver_desc),
            Settings.ACTION_DREAM_SETTINGS,
            R.drawable.ic_display
        ),
        SettingsShortcut(
            R.id.quick_sound,
            context.getString(R.string.settings_sound),
            context.getString(R.string.settings_sound_desc),
            Settings.ACTION_SOUND_SETTINGS,
            R.drawable.ic_sound
        ),
        SettingsShortcut(
            R.id.quick_apps,
            context.getString(R.string.settings_installed_apps),
            context.getString(R.string.settings_installed_apps_desc),
            Settings.ACTION_APPLICATION_SETTINGS,
            R.drawable.ic_apps
        )
    ),
    launcher
)
