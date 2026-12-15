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
    "System settings",
    listOf(
        SettingsShortcut(
            R.id.system_date,
            "Date & Time",
            "Open date, time and time-zone settings",
            Settings.ACTION_DATE_SETTINGS,
            R.drawable.ic_calendar
        ),
        SettingsShortcut(
            R.id.system_accessibility,
            "Accessibility",
            "Open accessibility options",
            Settings.ACTION_ACCESSIBILITY_SETTINGS,
            R.drawable.ic_accessibility
        ),
        SettingsShortcut(
            R.id.system_about,
            "About",
            "Open device information and build details",
            Settings.ACTION_DEVICE_INFO_SETTINGS,
            R.drawable.ic_info
        )
    ),
    launcher
)
