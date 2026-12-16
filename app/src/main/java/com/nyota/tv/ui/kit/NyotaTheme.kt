package com.nyota.tv.ui.kit

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.widget.TextView
import com.nyota.tv.R

object NyotaTheme {

    enum class Type(val sp: Float, val family: String = "sans-serif", val bold: Boolean = false) {
        WORDMARK(24f, "sans-serif", bold = true),
        PAGE_TITLE(30f, "sans-serif-medium"),
        OUTCOME(24f, "sans-serif-medium"),
        SECTION(20f, "sans-serif-medium"),
        CARD_TITLE(17f, "sans-serif-medium"),
        BODY(16f),
        SECONDARY(15f),
        CAPTION(14f),
        BUTTON(15f, "sans-serif-medium"),
        CLOCK(20f, "sans-serif-medium"),
        CODE(30f, "monospace")
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun color(context: Context, colorRes: Int): Int = context.getColor(colorRes)

    fun styleText(view: TextView, type: Type, colorRes: Int) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, type.sp)
        view.typeface = Typeface.create(
            type.family,
            if (type.bold) Typeface.BOLD else Typeface.NORMAL
        )
        view.setTextColor(color(view.context, colorRes))
    }

    fun cardBackground(context: Context, focused: Boolean = false): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(context, 14).toFloat()
            setColor(
                color(
                    context,
                    if (focused) R.color.nyota_surface_focused else R.color.nyota_surface
                )
            )
            setStroke(
                dp(context, if (focused) 2 else 1),
                color(
                    context,
                    if (focused) R.color.nyota_accent else R.color.nyota_outline
                )
            )
        }
}

enum class NyotaTone {
    NEUTRAL, SUCCESS, WARNING, ERROR;

    fun colorRes(): Int = when (this) {
        NEUTRAL -> R.color.nyota_text_secondary
        SUCCESS -> R.color.nyota_success
        WARNING -> R.color.nyota_warning
        ERROR -> R.color.nyota_error
    }
}
