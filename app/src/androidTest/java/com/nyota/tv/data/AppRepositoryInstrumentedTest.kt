package com.nyota.tv.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppRepositoryInstrumentedTest {

    @Test
    fun discoversUniqueAppsSortedByLabelAndExcludesSelf() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val apps = AppRepository(context).getLaunchableApps()

        assertTrue("device should expose at least one Leanback app", apps.isNotEmpty())
        assertEquals("package names must be unique", apps.size, apps.distinctBy { it.packageName }.size)
        assertTrue("the launcher must not list itself", apps.none { it.packageName == context.packageName })

        val labels = apps.map { it.label.lowercase() }
        assertEquals("apps must be sorted by label", labels.sorted(), labels)

        fun query(category: String) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(category),
                PackageManager.ResolveInfoFlags.of(0L)
            )
        } else {
            context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(category),
                0
            )
        }
        val expected = (query(Intent.CATEGORY_LEANBACK_LAUNCHER) +
            query(Intent.CATEGORY_LAUNCHER))
            .mapNotNull { it.activityInfo?.packageName }
            .filter { it != context.packageName }
            .toSet()
        assertTrue(
            "all launchable apps must be listed, including ones without CATEGORY_DEFAULT",
            apps.map { it.packageName }.containsAll(expected)
        )
    }
}
