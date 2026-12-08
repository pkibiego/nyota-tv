package com.nyota.tv.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

class AppRepository(private val context: Context) {

    @Suppress("DEPRECATION")
    fun getLaunchableApps(): List<AppInfo> {
        val packageManager = context.packageManager
        // Some TV apps declare only LEANBACK_LAUNCHER without CATEGORY_DEFAULT,
        // and some declare only the phone LAUNCHER category. Query both with
        // zero flags so neither kind is silently hidden.
        val activities = (
            queryLauncherActivities(packageManager, Intent.CATEGORY_LEANBACK_LAUNCHER) +
                queryLauncherActivities(packageManager, Intent.CATEGORY_LAUNCHER)
            ).distinctBy { it.activityInfo?.packageName }

        return activities
            .mapNotNull { resolveInfo ->
                val activityInfo = resolveInfo.activityInfo ?: return@mapNotNull null
                if (activityInfo.packageName == context.packageName) return@mapNotNull null

                val label = resolveInfo.loadLabel(packageManager)?.toString()
                    ?.takeIf { it.isNotBlank() }
                    ?: activityInfo.packageName

                AppInfo(
                    packageName = activityInfo.packageName,
                    label = label,
                    icon = resolveInfo.loadIcon(packageManager)
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    @Suppress("DEPRECATION")
    private fun queryLauncherActivities(
        packageManager: PackageManager,
        category: String
    ): List<android.content.pm.ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            packageManager.queryIntentActivities(intent, 0)
        }
    }

    fun launch(packageName: String): Boolean {
        val launchIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            packageManagerLeanbackIntent(packageName)
        } else {
            null
        } ?: context.packageManager.getLaunchIntentForPackage(packageName)

        return try {
            if (launchIntent == null) return false
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun packageManagerLeanbackIntent(packageName: String): Intent? {
        return try {
            context.packageManager.getLeanbackLaunchIntentForPackage(packageName)
        } catch (_: Exception) {
            null
        }
    }
}
