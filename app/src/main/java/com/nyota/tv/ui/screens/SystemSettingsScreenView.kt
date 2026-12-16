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
    context.getString(R.string.settings_system_settings),
    listOf(
        SettingsShortcut(
            R.id.system_main_settings,
            context.getString(R.string.settings_main_settings),
            context.getString(R.string.settings_main_settings_desc),
            Settings.ACTION_SETTINGS,
            R.drawable.ic_settings_gear
        ),
        SettingsShortcut(
            R.id.system_developer_options,
            context.getString(R.string.settings_developer_options),
            context.getString(R.string.settings_developer_options_desc),
            Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
            R.drawable.ic_developer
        ),
        SettingsShortcut(
            R.id.system_date,
            context.getString(R.string.settings_date_time),
            context.getString(R.string.settings_date_time_desc),
            Settings.ACTION_DATE_SETTINGS,
            R.drawable.ic_calendar
        ),
        SettingsShortcut(
            R.id.system_accessibility,
            context.getString(R.string.settings_accessibility),
            context.getString(R.string.settings_accessibility_desc),
            Settings.ACTION_ACCESSIBILITY_SETTINGS,
            R.drawable.ic_accessibility
        ),
        SettingsShortcut(
            R.id.system_about,
            context.getString(R.string.settings_about),
            context.getString(R.string.settings_about_desc),
            Settings.ACTION_DEVICE_INFO_SETTINGS,
            R.drawable.ic_info
        )
    ),
    launcher
)
