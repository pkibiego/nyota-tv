package com.nyota.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.data.FavoritesStore
import com.nyota.tv.system.ScreensaverPolicy
import com.nyota.tv.system.ScreensaverSetup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreensaverSetupTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences(
        FavoritesStore.PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    @After
    fun restoreHandledFlag() {
        // NyotaTestRunner keeps the first-run dialog away from the other UI tests.
        prefs.edit().putBoolean(FavoritesStore.KEY_SCREENSAVER_SETUP_HANDLED, true).commit()
    }

    @Test
    fun actsAtMostOnceAndRemembersIt() {
        prefs.edit().remove(FavoritesStore.KEY_SCREENSAVER_SETUP_HANDLED).commit()
        val store = FavoritesStore(context)
        val setup = ScreensaverSetup(context, store)

        val first = setup.evaluate()
        // Without the adb grant the user is asked; with it (or already selected) nothing to ask.
        if (!setup.canWriteSecureSettings() && first != ScreensaverPolicy.Action.NONE) {
            assertEquals(ScreensaverPolicy.Action.PROMPT, first)
        }
        assertTrue(store.isScreensaverSetupHandled())
        assertEquals(ScreensaverPolicy.Action.NONE, setup.evaluate())
    }
}
