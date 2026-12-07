package com.nyota.tv.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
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
        setPadding(dp(12), dp(14), dp(12), dp(12))
        background = tileBackground(false)

        iconView.layoutParams = LayoutParams(dp(64), dp(64))
        iconView.scaleType = ImageView.ScaleType.FIT_CENTER
        addView(iconView)

        labelView.apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val labelParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(40))
        labelParams.topMargin = dp(10)
        addView(labelView, labelParams)

        favoriteView.apply {
            text = "★"
            textSize = 12f
            setTextColor(context.getColor(R.color.nyota_accent))
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        addView(favoriteView, LayoutParams(LayoutParams.MATCH_PARENT, dp(16)))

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
