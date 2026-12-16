package com.nyota.tv.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesStoreTest {
    @Test
    fun preferencesKeysRemainStable() {
        assertEquals("nyota_preferences", FavoritesStore.PREFERENCES_NAME)
        assertEquals("favorite_packages", FavoritesStore.KEY_FAVORITES)
        assertEquals("hint_favourite_seen", FavoritesStore.KEY_HINT_FAVOURITE_SEEN)
    }
}
