package com.nyota.tv.ui.screens

import android.content.Context
import android.provider.Settings
import com.nyota.tv.R
import com.nyota.tv.system.SettingsLauncher

class SystemSettingsScreenView(
    context: Context,
    launcher: SettingsLauncher
) : SettingsShortcutScreenView(
    context,
    "System Settings",
    listOf(
        SettingsShortcut(
            R.id.system_network,
            "Network & Internet",
            "Open network, Wi-Fi and internet settings",
            Settings.ACTION_WIRELESS_SETTINGS
        ),
        SettingsShortcut(
            R.id.system_date,
            "Date & Time",
            "Open date, time and time-zone settings",
            Settings.ACTION_DATE_SETTINGS
        ),
        SettingsShortcut(
            R.id.system_accessibility,
            "Accessibility",
            "Open accessibility options",
            Settings.ACTION_ACCESSIBILITY_SETTINGS
        ),
        SettingsShortcut(
            R.id.system_about,
            "About",
            "Open device information and build details",
            Settings.ACTION_DEVICE_INFO_SETTINGS
        )
    ),
    launcher
)
