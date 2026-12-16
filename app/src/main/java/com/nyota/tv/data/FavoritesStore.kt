package com.nyota.tv.data

import android.content.Context

class FavoritesStore(context: Context) {
    private val preferences = context.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    fun getFavorites(): Set<String> =
        preferences.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun isFavorite(packageName: String): Boolean =
        getFavorites().contains(packageName)

    fun isFavouriteHintSeen(): Boolean =
        preferences.getBoolean(KEY_HINT_FAVOURITE_SEEN, false)

    fun markFavouriteHintSeen() {
        preferences.edit().putBoolean(KEY_HINT_FAVOURITE_SEEN, true).apply()
    }

    /** True once the first-run screensaver setup has applied or offered the screensaver. */
    fun isScreensaverSetupHandled(): Boolean =
        preferences.getBoolean(KEY_SCREENSAVER_SETUP_HANDLED, false)

    fun markScreensaverSetupHandled() {
        preferences.edit().putBoolean(KEY_SCREENSAVER_SETUP_HANDLED, true).apply()
    }

    fun toggle(packageName: String): Boolean {
        val updated = getFavorites().toMutableSet()
        val nowFavorite = if (updated.contains(packageName)) {
            updated.remove(packageName)
            false
        } else {
            updated.add(packageName)
            true
        }

        preferences.edit().putStringSet(KEY_FAVORITES, updated).apply()
        return nowFavorite
    }

    companion object {
        const val PREFERENCES_NAME = "nyota_preferences"
        const val KEY_FAVORITES = "favorite_packages"
        const val KEY_HINT_FAVOURITE_SEEN = "hint_favourite_seen"
        const val KEY_SCREENSAVER_SETUP_HANDLED = "screensaver_setup_handled"
    }
}
