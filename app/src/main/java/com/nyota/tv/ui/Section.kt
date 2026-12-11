package com.nyota.tv.ui

import com.nyota.tv.R

enum class Section(val label: String, val id: Int) {
    HOME("Home", R.id.nav_home),
    ALL_APPS("Other Apps", R.id.nav_all_apps),
    PROTECTION("Protection", R.id.nav_protection),
    SETTINGS("Settings", R.id.nav_settings),
    QUICK_SETTINGS("Quick Settings", R.id.nav_quick_settings),
    SYSTEM_SETTINGS("System Settings", R.id.nav_system_settings)
}
