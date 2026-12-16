package com.nyota.tv.dream

import android.service.dreams.DreamService

/**
 * Nyota's screensaver ("Daydream"). Android starts it after the TV has been idle; any key press
 * or remote button wakes the TV, because the dream is not interactive.
 *
 * It is selectable under Settings > Device preferences > Screen saver. Home has a shortcut to
 * that screen under Settings > TV shortcuts.
 */
class NyotaDreamService : DreamService() {

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        // Ask the panel to dim: this is a mostly black screen, and a lower backlight also
        // helps with burn-in. Many TVs ignore the hint, which is harmless.
        isScreenBright = false
        setContentView(NyotaSkyView(this))
    }
}
