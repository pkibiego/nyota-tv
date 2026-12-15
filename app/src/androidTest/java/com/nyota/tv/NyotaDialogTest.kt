package com.nyota.tv

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.ui.kit.NyotaDialog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NyotaDialogTest {

    @Test
    fun resetDialogNeedsConfirmationAndShowsBothActions() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var confirmed = false
            scenario.onActivity { activity ->
                val dialog = NyotaDialog.confirm(
                    activity,
                    "Reset protection?",
                    "This removes this TV's pairing, keys and protection tunnel. " +
                        "You'll need to pair it again.",
                    "Reset protection",
                    destructive = true
                ) { confirmed = true }

                val root = dialog.window!!.decorView
                assertNotNull(findButton(root, "Cancel"))
                val confirmButton = findButton(root, "Reset protection")
                assertNotNull(confirmButton)
                assertFalse("confirm must not fire before the user presses it", confirmed)

                findButton(root, "Cancel")!!.performClick()
                assertFalse("cancel must not reset protection", confirmed)
                assertFalse("cancel dismisses the dialog", dialog.isShowing)
            }
        }
    }

    private fun findButton(view: View, label: String): Button? {
        if (view is Button && view.text.toString() == label) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findButton(view.getChildAt(index), label)?.let { return it }
            }
        }
        return null
    }
}
