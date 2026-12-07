package com.nyota.tv

import android.widget.GridLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @Test
    fun homeRendersFavouritesAndApplications() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val favourites = activity.findViewById<GridLayout>(R.id.favorites_grid)
                val apps = activity.findViewById<GridLayout>(R.id.apps_grid)
                val count = activity.findViewById<TextView>(R.id.app_count)

                assertNotNull("favourites grid must exist", favourites)
                assertNotNull("apps grid must exist", apps)
                assertNotNull("app count must exist", count)
                assertNotNull("refresh button must exist", activity.findViewById<TextView>(R.id.refresh_button))

                assertTrue("favourites area must show a hint or tile", favourites.childCount > 0)
                assertTrue("apps grid must contain tiles or an empty state", apps.childCount > 0)
                assertTrue("app count must be populated", count.text.endsWith("installed"))
                assertFalse("device should expose at least one Leanback app", count.text.startsWith("0 "))
            }
        }
    }
}
