package com.nyota.tv

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtectionScreenTest {

    @Test
    fun protectionIsHonestlyNotConfigured() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_protection).performClick()

                listOf(
                    R.id.protection_tunnel_status,
                    R.id.protection_dns_status,
                    R.id.protection_backend_status
                ).forEach { id ->
                    assertEquals(
                        "Not configured",
                        activity.findViewById<TextView>(id).text.toString()
                    )
                }

                val setup = activity.findViewById<Button>(R.id.protection_setup_button)
                assertFalse("setup must be disabled until Nyota Control exists", setup.isEnabled)

                val body = activity.findViewById<View>(R.id.section_content)
                assertTrue(body.findViewById<TextView>(R.id.protection_tunnel_status) != null)
                assertFalse("must not claim a connected tunnel", body.text().contains("Connected"))

                activity.findViewById<View>(R.id.protection_back_home).performClick()
                assertNotNull(
                    "Back to Home must attach the Home section",
                    activity.findViewById<View>(R.id.home_apps_grid)
                )
            }
        }
    }

    private fun View.text(): String {
        if (this is TextView) return text.toString()
        if (this is ViewGroup) {
            return (0 until childCount).joinToString(" ") { getChildAt(it).text() }
        }
        return ""
    }
}
