package com.nyota.tv.ui.kit

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import com.nyota.tv.R

class NyotaButton @JvmOverloads constructor(
    context: Context,
    private val variant: Variant = Variant.SECONDARY,
    label: String = ""
) : Button(context) {

    enum class Variant { PRIMARY, SECONDARY, GHOST, DESTRUCTIVE }

    init {
        isAllCaps = false
        isFocusable = true
        isFocusableInTouchMode = true
        minimumHeight = NyotaTheme.dp(context, 44)
        minHeight = NyotaTheme.dp(context, 44)
        setPadding(NyotaTheme.dp(context, 22), 0, NyotaTheme.dp(context, 22), 0)
        gravity = Gravity.CENTER
        includeFontPadding = false
        stateListAnimator = null
        if (label.isNotEmpty()) text = label
        setOnFocusChangeListener { _, _ -> applyStyle() }
        applyStyle()
    }

    fun setLabel(value: String) {
        text = value
    }

    fun applyStyle() {
        val focused = isFocused
        val backgroundFill: Int
        val strokeWidth: Int
        val strokeColor: Int
        val textColorRes: Int

        when (variant) {
            Variant.PRIMARY -> {
                backgroundFill = NyotaTheme.color(context, R.color.nyota_accent)
                strokeWidth = if (focused) NyotaTheme.dp(context, 2) else 0
                strokeColor = NyotaTheme.color(context, R.color.nyota_text_primary)
                textColorRes = R.color.nyota_on_accent
            }
            Variant.SECONDARY -> {
                backgroundFill = NyotaTheme.color(
                    context,
                    if (focused) R.color.nyota_surface_focused else R.color.nyota_surface_elevated
                )
                strokeWidth = NyotaTheme.dp(context, if (focused) 2 else 1)
                strokeColor = NyotaTheme.color(
                    context,
                    if (focused) R.color.nyota_accent else R.color.nyota_outline
                )
                textColorRes = R.color.nyota_text_primary
            }
            Variant.GHOST -> {
                backgroundFill = if (focused) {
                    NyotaTheme.color(context, R.color.nyota_surface_focused)
                } else {
                    Color.TRANSPARENT
                }
                strokeWidth = if (focused) NyotaTheme.dp(context, 2) else 0
                strokeColor = NyotaTheme.color(context, R.color.nyota_accent)
                textColorRes = if (focused) {
                    R.color.nyota_text_primary
                } else {
                    R.color.nyota_text_secondary
                }
            }
            Variant.DESTRUCTIVE -> {
                backgroundFill = NyotaTheme.color(
                    context,
                    if (focused) R.color.nyota_surface_focused else R.color.nyota_surface
                )
                strokeWidth = NyotaTheme.dp(context, if (focused) 2 else 1)
                strokeColor = NyotaTheme.color(context, R.color.nyota_error)
                textColorRes = R.color.nyota_error
            }
        }

        background = GradientDrawable().apply {
            cornerRadius = NyotaTheme.dp(context, 10).toFloat()
            setColor(backgroundFill)
            if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
        }
        NyotaTheme.styleText(this, NyotaTheme.Type.BUTTON, textColorRes)
        isAllCaps = false
    }
}

class NyotaSegmentedButton @JvmOverloads constructor(
    context: Context,
    label: String = ""
) : Button(context) {

    init {
        isAllCaps = false
        isFocusable = true
        isFocusableInTouchMode = true
        minimumHeight = NyotaTheme.dp(context, 44)
        minHeight = NyotaTheme.dp(context, 44)
        setPadding(NyotaTheme.dp(context, 18), 0, NyotaTheme.dp(context, 18), 0)
        gravity = Gravity.CENTER
        includeFontPadding = false
        stateListAnimator = null
        if (label.isNotEmpty()) text = label
        setOnFocusChangeListener { _, _ -> applyStyle() }
        applyStyle()
    }

    override fun setSelected(value: Boolean) {
        super.setSelected(value)
        applyStyle()
    }

    private fun applyStyle() {
        val focused = isFocused
        background = GradientDrawable().apply {
            cornerRadius = NyotaTheme.dp(context, 10).toFloat()
            setColor(
                when {
                    focused -> NyotaTheme.color(context, R.color.nyota_surface_focused)
                    isSelected -> NyotaTheme.color(context, R.color.nyota_surface_elevated)
                    else -> Color.TRANSPARENT
                }
            )
            when {
                focused -> setStroke(
                    NyotaTheme.dp(context, 2),
                    NyotaTheme.color(context, R.color.nyota_accent)
                )
                isSelected -> setStroke(
                    NyotaTheme.dp(context, 1),
                    NyotaTheme.color(context, R.color.nyota_outline)
                )
            }
        }
        val textColorRes = when {
            isSelected -> R.color.nyota_accent
            focused -> R.color.nyota_text_primary
            else -> R.color.nyota_text_secondary
        }
        NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, textColorRes)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        isAllCaps = false
    }
}
