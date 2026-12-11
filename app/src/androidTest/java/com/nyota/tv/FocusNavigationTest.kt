package com.nyota.tv

import android.view.KeyEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusNavigationTest {

    @Test
    fun dpadMovesFromTopBarIntoContent() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.nav_all_apps).requestFocus()
            }

            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            sendKey(KeyEvent.KEYCODE_DPAD_DOWN)
            scenario.onActivity { activity ->
                val contentFocus = activity.currentFocus
                assertNotNull("Down must leave the top bar for the section", contentFocus)
                assertNotEquals(R.id.nav_all_apps, contentFocus?.id)
                assertNotEquals(R.id.nav_settings, contentFocus?.id)
            }
        }
    }

    private fun sendKey(keyCode: Int) {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
    }
}
