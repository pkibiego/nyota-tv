package com.nyota.tv

import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @Test
    fun homeShowsProtectionSummaryAndAppPreview() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(R.id.home_apps_grid))
                assertNotNull(activity.findViewById<View>(R.id.home_protection_button))

                val status = activity.findViewById<TextView>(R.id.home_protection_status)
                assertTrue(status.text.toString().contains("not been set up"))
                assertNotNull(activity.findViewById<View>(R.id.home_recents_hint))
            }
        }
    }
}
