package com.nyota.tv.protection.config

import android.content.Context
import com.nyota.tv.protection.ProtectionMode

class ProtectionModeStore(context: Context) {
    private val prefs = context.getSharedPreferences("nyota_protection_mode", Context.MODE_PRIVATE)

    fun savedMode(): String? = prefs.getString(KEY_MODE, null)

    fun saveMode(mode: ProtectionMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
    }

    fun publicAutoConnect(): Boolean = prefs.getBoolean(KEY_PUBLIC_AUTO_CONNECT, false)

    fun savePublicAutoConnect(value: Boolean) {
        prefs.edit().putBoolean(KEY_PUBLIC_AUTO_CONNECT, value).apply()
    }

    private companion object {
        const val KEY_MODE = "mode"
        const val KEY_PUBLIC_AUTO_CONNECT = "public_auto_connect"
    }
}
