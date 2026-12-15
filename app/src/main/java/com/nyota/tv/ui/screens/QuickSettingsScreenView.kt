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
    "TV shortcuts",
    listOf(
        SettingsShortcut(
            R.id.quick_wifi,
            "Wi-Fi",
            "Open network and Wi-Fi settings",
            Settings.ACTION_WIFI_SETTINGS,
            R.drawable.ic_wifi
        ),
        SettingsShortcut(
            R.id.quick_bluetooth,
            "Bluetooth",
            "Open Bluetooth settings",
            Settings.ACTION_BLUETOOTH_SETTINGS,
            R.drawable.ic_bluetooth
        ),
        SettingsShortcut(
            R.id.quick_display,
            "Display",
            "Open display and picture settings",
            Settings.ACTION_DISPLAY_SETTINGS,
            R.drawable.ic_display
        ),
        SettingsShortcut(
            R.id.quick_sound,
            "Sound",
            "Open sound and audio settings",
            Settings.ACTION_SOUND_SETTINGS,
            R.drawable.ic_sound
        ),
        SettingsShortcut(
            R.id.quick_apps,
            "Installed Apps",
            "Open the installed applications list",
            Settings.ACTION_APPLICATION_SETTINGS,
            R.drawable.ic_apps
        )
    ),
    launcher
)
