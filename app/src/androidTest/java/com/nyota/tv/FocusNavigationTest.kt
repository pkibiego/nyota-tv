package com.nyota.tv

import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusNavigationTest {

    @Test
    fun dpadMovesFromRailIntoContent() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_home).requestFocus()
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            sendKey(KeyEvent.KEYCODE_DPAD_DOWN)
            scenario.onActivity { activity ->
                assertEquals(R.id.nav_all_apps, activity.currentFocus?.id)
            }

            sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            scenario.onActivity { activity ->
                val contentFocus = activity.currentFocus
                assertNotNull("Right must move focus into the section", contentFocus)
                assertNotEquals(R.id.nav_all_apps, contentFocus?.id)
            }
        }
    }

    private fun sendKey(keyCode: Int) {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
    }
}
