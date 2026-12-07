package com.nyota.tv

import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavRailTest {

    @Test
    fun railSelectsSectionsAndStatusIsHonest() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val content = activity.findViewById<FrameLayout>(R.id.section_content)
                assertNotNull(content)

                listOf(
                    R.id.nav_all_apps,
                    R.id.nav_protection,
                    R.id.nav_quick_settings,
                    R.id.nav_system_settings
                ).forEach { assertNotNull(activity.findViewById<android.view.View>(it)) }

                activity.findViewById<android.view.View>(R.id.nav_all_apps).performClick()
                assertTrue("content host must have a section attached", content.childCount > 0)

                val chip = activity.findViewById<TextView>(R.id.status_protection)
                assertTrue(chip.text.toString().contains("Not configured"))
                assertTrue(activity.findViewById<TextView>(R.id.status_clock).text.isNotBlank())
                assertNotNull(activity.findViewById<TextView>(R.id.status_network))

                activity.onBackPressed()
                assertTrue("Back must leave a section attached", content.childCount > 0)
            }
        }
    }
}
