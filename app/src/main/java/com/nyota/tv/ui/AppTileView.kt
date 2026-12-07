package com.nyota.tv.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.data.AppInfo

class AppTileView(context: Context) : LinearLayout(context) {
    private val iconView = ImageView(context)
    private val labelView = TextView(context)
    private val favoriteView = TextView(context)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        isFocusable = true
        isFocusableInTouchMode = true
        clipChildren = false
        clipToPadding = false
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background = tileBackground(false)

        iconView.apply {
            layoutParams = LayoutParams(dp(70), dp(70))
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(14, 19, 27))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(14).toFloat())
                }
            }
            clipToOutline = true
        }
        addView(iconView)

        labelView.apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        val labelRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        labelRow.addView(labelView, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        favoriteView.apply {
            text = "★"
            textSize = 14f
            setTextColor(context.getColor(R.color.nyota_accent))
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        labelRow.addView(favoriteView, LayoutParams(dp(18), dp(18)))

        val labelRowParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(36))
        labelRowParams.topMargin = dp(8)
        addView(labelRow, labelRowParams)

        setOnFocusChangeListener { _, hasFocus ->
            background = tileBackground(hasFocus)
            scaleX = if (hasFocus) 1.045f else 1f
            scaleY = if (hasFocus) 1.045f else 1f
            elevation = if (hasFocus) dp(8).toFloat() else 0f
        }
    }

    fun bind(app: AppInfo, favorite: Boolean) {
        iconView.setImageDrawable(app.icon)
        labelView.text = app.label
        favoriteView.visibility = if (favorite) View.VISIBLE else View.GONE
        contentDescription = if (favorite) "${app.label}, favourite" else app.label
        tag = app.packageName
    }

    private fun tileBackground(focused: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(
                if (focused) Color.rgb(42, 52, 67)
                else Color.rgb(25, 31, 41)
            )
            if (focused) {
                setStroke(dp(2), context.getColor(R.color.nyota_accent))
            } else {
                setStroke(dp(1), Color.rgb(43, 51, 64))
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
