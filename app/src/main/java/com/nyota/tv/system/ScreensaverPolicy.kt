package com.nyota.tv.system

/**
 * Pure decision logic for first-run screensaver setup (no Android types, JVM-testable).
 *
 * Android only lets an app write the screensaver setting if it holds WRITE_SECURE_SETTINGS,
 * which cannot be requested at runtime. It is granted over adb:
 * `adb shell pm grant com.nyota.tv android.permission.WRITE_SECURE_SETTINGS`.
 *
 * - Permission granted (someone deliberately ran adb): apply it once, silently.
 * - Otherwise: ask once, then open the system screen saver settings.
 * - Either way we only act once; afterwards the user's own choice is never overridden.
 */
object ScreensaverPolicy {

    enum class Action { NONE, APPLY, PROMPT }

    fun decide(
        alreadyHandled: Boolean,
        ourDreamSelected: Boolean,
        canWriteSecureSettings: Boolean
    ): Action = when {
        ourDreamSelected -> Action.NONE
        alreadyHandled -> Action.NONE
        canWriteSecureSettings -> Action.APPLY
        else -> Action.PROMPT
    }

    /**
     * True when [raw] (the value of `screensaver_components`, a comma-separated list of
     * components) contains the given component. Accepts both the full form
     * `pkg/pkg.dream.Cls` and the short form `pkg/.dream.Cls`.
     */
    fun containsComponent(raw: String?, packageName: String, className: String): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.split(',').any { entry ->
            val trimmed = entry.trim()
            val slash = trimmed.indexOf('/')
            if (slash <= 0 || slash == trimmed.length - 1) return@any false
            val pkg = trimmed.substring(0, slash)
            var cls = trimmed.substring(slash + 1)
            if (cls.startsWith(".")) cls = pkg + cls
            pkg == packageName && cls == className
        }
    }
}
