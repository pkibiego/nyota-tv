package com.nyota.tv.ui.kit

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R

/** Floating key-hint pill shown while an app card is focused on Home. */
class NyotaKeyHint(context: Context) : LinearLayout(context) {

    private var shown = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = false
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(NyotaTheme.color(context, R.color.nyota_surface))
            setStroke(dp(1), NyotaTheme.color(context, R.color.nyota_outline))
        }
        addView(keyCap(R.string.key_hold_ok))
        addView(label(R.string.hint_menu_favourite), labelParams())
        addView(divider(), dividerParams())
        addView(keyCap(R.string.key_ok))
        addView(label(R.string.hint_ok_open), labelParams())
        addView(divider(), dividerParams())
        addView(keyCap(R.string.key_menu))
        addView(label(R.string.hint_menu_favourite), labelParams())
        visibility = INVISIBLE
        alpha = 0f
    }

    fun setVisible(show: Boolean) {
        if (show == shown) return
        shown = show
        animate().cancel()
        if (show) {
            visibility = VISIBLE
            if (ValueAnimator.areAnimatorsEnabled()) {
                alpha = 0f
                animate().alpha(1f).setDuration(150L).start()
            } else {
                alpha = 1f
            }
        } else if (ValueAnimator.areAnimatorsEnabled()) {
            animate().alpha(0f).setDuration(150L).withEndAction {
                if (!shown) visibility = INVISIBLE
            }.start()
        } else {
            alpha = 0f
            visibility = INVISIBLE
        }
    }

    private fun keyCap(textRes: Int): TextView = TextView(context).apply {
        text = context.getString(textRes)
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_primary)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        includeFontPadding = false
        setPadding(dp(7), dp(2), dp(7), dp(2))
        background = GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(NyotaTheme.color(context, R.color.nyota_surface_elevated))
            setStroke(dp(1), NyotaTheme.color(context, R.color.nyota_outline))
        }
    }

    private fun label(textRes: Int): TextView = TextView(context).apply {
        text = context.getString(textRes)
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_secondary)
        includeFontPadding = false
    }

    private fun labelParams() = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
        leftMargin = dp(6)
    }

    private fun divider(): View = View(context).apply {
        setBackgroundColor(NyotaTheme.color(context, R.color.nyota_outline))
    }

    private fun dividerParams() = LayoutParams(dp(1), dp(14)).apply {
        leftMargin = dp(12)
        rightMargin = dp(12)
    }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
