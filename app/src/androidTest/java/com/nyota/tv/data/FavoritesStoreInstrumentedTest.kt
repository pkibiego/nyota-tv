package com.nyota.tv.data

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoritesStoreInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var preferences: SharedPreferences
    private var originalFavourites: Set<String>? = null

    @Before
    fun clearFavourites() {
        preferences = context.getSharedPreferences(FavoritesStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
        originalFavourites = preferences.getStringSet(FavoritesStore.KEY_FAVORITES, null)?.toSet()
        preferences.edit().clear().commit()
    }

    @After
    fun restoreFavourites() {
        preferences.edit().clear().commit()
        val original = originalFavourites
        if (original == null) {
            preferences.edit().remove(FavoritesStore.KEY_FAVORITES).commit()
        } else {
            preferences.edit().putStringSet(FavoritesStore.KEY_FAVORITES, original).commit()
        }
    }

    @Test
    fun togglePersistsAcrossStoreInstancesAndRemoves() {
        val store = FavoritesStore(context)

        assertFalse(store.isFavorite("com.example.test"))
        assertTrue("first toggle adds the favourite", store.toggle("com.example.test"))
        assertTrue("favourite survives a new store instance", FavoritesStore(context).isFavorite("com.example.test"))

        assertFalse("second toggle removes the favourite", store.toggle("com.example.test"))
        assertFalse(FavoritesStore(context).isFavorite("com.example.test"))
    }
}
