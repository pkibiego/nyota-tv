package com.nyota.tv

import android.content.Context
import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import com.nyota.tv.data.FavoritesStore

/**
 * Marks first-run screensaver setup as handled before any test starts, so its one-time dialog
 * never appears over Home and steals focus from the existing UI tests.
 */
class NyotaTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle?) {
        targetContext
            .getSharedPreferences(FavoritesStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(FavoritesStore.KEY_SCREENSAVER_SETUP_HANDLED, true)
            .commit()
        super.onCreate(arguments)
    }
}
