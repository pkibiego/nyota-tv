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
    }
}
