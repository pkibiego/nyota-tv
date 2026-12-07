package com.nyota.tv.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R

class NavRailView(context: Context) : LinearLayout(context) {

    var onSectionSelected: (Section) -> Unit = {}
    var onSectionEntered: (Section) -> Unit = {}

    private val items = linkedMapOf<Section, NavItemView>()

    init {
        orientation = VERTICAL
        setBackgroundColor(context.getColor(R.color.nyota_surface))
        setPadding(dp(12), dp(16), dp(12), dp(16))

        Section.entries.forEach { section ->
            val item = NavItemView(context, section)
            items[section] = item
            addView(item, LayoutParams(LayoutParams.MATCH_PARENT, dp(56)).apply {
                bottomMargin = dp(6)
            })
        }
        setSelected(Section.HOME)
    }

    fun setSelected(section: Section) {
        items.forEach { (candidate, item) -> item.setSectionSelected(candidate == section) }
    }

    fun focusItem(section: Section) {
        items[section]?.requestFocus()
    }

    private inner class NavItemView(context: Context, private val section: Section) :
        LinearLayout(context) {

        private val marker = TextView(context)
        private val label = TextView(context)

        init {
            id = section.id
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(12), 0, dp(12), 0)
            contentDescription = section.label

            marker.text = "✦"
            marker.textSize = 16f
            marker.gravity = Gravity.CENTER
            addView(marker, LayoutParams(dp(28), LayoutParams.MATCH_PARENT))

            label.text = section.label
            label.textSize = 16f
            label.gravity = Gravity.CENTER_VERTICAL
            label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            addView(label, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

            setOnClickListener {
                onSectionSelected(section)
                onSectionEntered(section)
            }
            setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) onSectionSelected(section)
                refresh()
            }
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_UP &&
                    (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_CENTER)
                ) {
                    onSectionEntered(section)
                    true
                } else {
                    false
                }
            }
            refresh()
        }

        fun setSectionSelected(selected: Boolean) {
            isSelected = selected
            refresh()
        }

        private fun refresh() {
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(
                    if (isSelected) context.getColor(R.color.nyota_surface_elevated)
                    else Color.TRANSPARENT
                )
                if (isFocused) setStroke(dp(2), context.getColor(R.color.nyota_accent))
            }
            val active = isSelected || isFocused
            marker.setTextColor(
                context.getColor(if (active) R.color.nyota_accent else R.color.nyota_text_muted)
            )
            label.setTextColor(
                context.getColor(
                    if (active) R.color.nyota_text_primary else R.color.nyota_text_secondary
                )
            )
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
