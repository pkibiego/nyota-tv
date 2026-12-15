package com.nyota.tv.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.provider.Settings

class SettingsLauncher(private val context: Context) {

    enum class Result {
        DIRECT,
        FALLBACK,
        FAILED
    }

    /**
     * Resolves a settings action to an explicit system-app component.
     * Returning null means no trusted system activity handles the action.
     */
    fun destinationFor(action: String): Intent? =
        trustedSystemActivity(action)?.let { explicitIntent(action, it) }

    fun open(action: String): Result {
        val direct = destinationFor(action)
        if (direct != null) {
            return start(direct, Result.DIRECT)
        }

        val fallback = destinationFor(Settings.ACTION_SETTINGS) ?: return Result.FAILED
        return start(fallback, Result.FALLBACK)
    }

    private fun trustedSystemActivity(action: String): ResolveInfo? {
        val intent = Intent(action).addCategory(Intent.CATEGORY_DEFAULT)
        return context.packageManager.queryIntentActivities(intent, 0)
            .firstOrNull { info ->
                val flags = info.activityInfo.applicationInfo.flags
                val isSystem = flags and ApplicationInfo.FLAG_SYSTEM != 0 ||
                    flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
                isSystem && SettingsDestinations.isUsableSystemDestination(
                    info.activityInfo.packageName,
                    info.activityInfo.name
                )
            }
    }

    private fun explicitIntent(action: String, info: ResolveInfo): Intent =
        Intent(action).apply {
            component = ComponentName(info.activityInfo.packageName, info.activityInfo.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    private fun start(intent: Intent, success: Result): Result =
        try {
            context.startActivity(intent)
            success
        } catch (_: Exception) {
            Result.FAILED
        }
}


/**
 * Some TVs resolve settings actions to placeholder stubs or the generic chooser activity.
 * Treat those as unavailable so [SettingsLauncher.open] falls back to the main TV settings
 * menu instead of opening a dead screen.
 */
object SettingsDestinations {
    fun isUsableSystemDestination(packageName: String, activityName: String): Boolean {
        if (packageName.contains("frameworkpackagestubs")) return false
        if (activityName.contains("SettingsStub")) return false
        if (activityName.contains("ResolverActivity")) return false
        return true
    }
}
