package com.nyota.tv.system

import android.content.Context
import android.content.Intent
import android.provider.Settings

class SettingsLauncher(private val context: Context) {

    enum class Result {
        DIRECT,
        FALLBACK,
        FAILED
    }

    fun destinationFor(action: String): Intent = Intent(action)

    fun open(action: String): Result {
        val direct = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (direct.resolveActivity(context.packageManager) != null) {
            return try {
                context.startActivity(direct)
                Result.DIRECT
            } catch (_: Exception) {
                openFallback()
            }
        }
        return openFallback()
    }

    private fun openFallback(): Result {
        val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(fallback)
            Result.FALLBACK
        } catch (_: Exception) {
            Result.FAILED
        }
    }
}
