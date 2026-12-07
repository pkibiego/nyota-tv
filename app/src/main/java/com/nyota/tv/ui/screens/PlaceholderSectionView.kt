package com.nyota.tv.ui.screens

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.ui.LauncherSectionView

/** Temporary section body used until Tasks 5–8 install the real screens. */
class PlaceholderSectionView(context: Context, private val title: String) :
    LinearLayout(context), LauncherSectionView {

    private val action = Button(context)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(32), dp(20), dp(32), dp(20))

        val heading = TextView(context).apply {
            id = R.id.section_placeholder_title
            text = title
            textSize = 30f
            setTextColor(context.getColor(R.color.nyota_text_primary))
            gravity = Gravity.CENTER
        }
        addView(heading)

        action.text = "Placeholder"
        action.isFocusable = true
        addView(action)
    }

    override val root: View get() = this

    override fun focusFirst() {
        action.requestFocus()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
