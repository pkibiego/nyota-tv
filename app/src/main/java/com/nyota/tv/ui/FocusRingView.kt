package com.nyota.tv.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.nyota.tv.R
import com.nyota.tv.ui.kit.NyotaTheme

/**
 * Draws the focused card ring above the card content so banners cannot cover it.
 * Paints and rectangles are preallocated; focusing only toggles visibility.
 */
class FocusRingView(context: Context) : View(context) {

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(4).toFloat()
        color = NyotaTheme.color(context, R.color.nyota_accent)
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(10).toFloat()
        color = NyotaTheme.color(context, R.color.nyota_accent)
        alpha = 70
        strokeJoin = Paint.Join.ROUND
    }
    private val ringRect = RectF()
    private val glowRect = RectF()
    private val radius = dp(12).toFloat()

    init {
        isFocusable = false
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = INVISIBLE
        setWillNotDraw(false)
    }

    fun setFocused(focused: Boolean) {
        visibility = if (focused) VISIBLE else INVISIBLE
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val glowInset = glowPaint.strokeWidth / 2f
        val ringInset = ringPaint.strokeWidth / 2f
        glowRect.set(glowInset, glowInset, w - glowInset, h - glowInset)
        ringRect.set(ringInset, ringInset, w - ringInset, h - ringInset)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRoundRect(glowRect, radius, radius, glowPaint)
        canvas.drawRoundRect(ringRect, radius, radius, ringPaint)
    }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
