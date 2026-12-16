package com.nyota.tv.system

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import com.nyota.tv.data.FavoritesStore
import com.nyota.tv.dream.NyotaDreamService

/**
 * Makes "Nyota night sky" the TV's screensaver, once, when that is allowed (see
 * [ScreensaverPolicy]). The caller shows a prompt when [evaluate] returns PROMPT.
 */
class ScreensaverSetup(
    private val context: Context,
    private val store: FavoritesStore
) {
    private val component = ComponentName(context, NyotaDreamService::class.java)

    fun isSelected(): Boolean =
        ScreensaverPolicy.containsComponent(
            Settings.Secure.getString(context.contentResolver, KEY_COMPONENTS),
            context.packageName,
            NyotaDreamService::class.java.name
        )

    fun canWriteSecureSettings(): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Decides what to do and, for APPLY, does it. Always records that setup has been handled
     * (except when it already was), so the user is never asked or overridden twice.
     */
    fun evaluate(): ScreensaverPolicy.Action {
        val selected = isSelected()
        val handled = store.isScreensaverSetupHandled()
        val action = ScreensaverPolicy.decide(handled, selected, canWriteSecureSettings())
        if (!handled) store.markScreensaverSetupHandled()
        return when (action) {
            ScreensaverPolicy.Action.APPLY ->
                if (apply()) ScreensaverPolicy.Action.APPLY else ScreensaverPolicy.Action.PROMPT
            else -> action
        }
    }

    /** Writes the screensaver setting. Returns false if the system refuses it. */
    fun apply(): Boolean =
        try {
            val resolver = context.contentResolver
            Settings.Secure.putString(resolver, KEY_COMPONENTS, component.flattenToString()) &&
                Settings.Secure.putInt(resolver, KEY_ENABLED, 1)
        } catch (_: SecurityException) {
            false
        }

    private companion object {
        const val KEY_COMPONENTS = "screensaver_components"
        const val KEY_ENABLED = "screensaver_enabled"
    }
}
