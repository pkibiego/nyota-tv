package com.nyota.tv.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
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
import com.nyota.tv.ui.kit.NyotaTheme

class AppTileView(context: Context) : LinearLayout(context) {
    private val iconView = ImageView(context)
    private val labelView = TextView(context)
    private val favoriteView = TextView(context)
    private var label: String = ""
    private var isFavourite: Boolean = false
    private val focusedRing = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(Color.TRANSPARENT)
        setStroke(dp(4), NyotaTheme.color(context, R.color.nyota_accent))
    }
    private val labelMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val labelBold = Typeface.create("sans-serif-medium", Typeface.BOLD)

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
            setBackgroundColor(NyotaTheme.color(context, R.color.nyota_icon_background))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(14).toFloat())
                }
            }
            clipToOutline = true
        }
        addView(iconView)

        labelView.apply {
            NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_primary)
            typeface = labelMedium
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
            textSize = 14f
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        labelRow.addView(favoriteView, LayoutParams(dp(18), dp(18)))

        val labelRowParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(36))
        labelRowParams.topMargin = dp(8)
        addView(labelRow, labelRowParams)

        setOnFocusChangeListener { _, hasFocus ->
            background = tileBackground(hasFocus)
            foreground = if (hasFocus) focusedRing else null
            labelView.setTextColor(
                NyotaTheme.color(
                    context,
                    if (hasFocus) R.color.nyota_accent else R.color.nyota_text_primary
                )
            )
            labelView.typeface = if (hasFocus) labelBold else labelMedium
            scaleX = if (hasFocus) 1.045f else 1f
            scaleY = if (hasFocus) 1.045f else 1f
            elevation = if (hasFocus) dp(8).toFloat() else 0f
            updateFavouriteIndicator(hasFocus)
            if (hasFocus) {
                post {
                    val pad = dp(16)
                    requestRectangleOnScreen(
                        Rect(-pad, -pad, width + pad, height + pad),
                        false
                    )
                }
            }
        }
    }

    fun bind(app: AppInfo, favorite: Boolean) {
        label = app.label
        isFavourite = favorite
        iconView.setImageDrawable(app.icon)
        labelView.text = app.label
        updateFavouriteIndicator(isFocused)
        contentDescription = contentDescriptionFor()
        tag = app.packageName
    }

    private fun updateFavouriteIndicator(focused: Boolean) {
        when {
            isFavourite -> {
                favoriteView.setText(R.string.star_filled)
                favoriteView.setTextColor(NyotaTheme.color(context, R.color.nyota_accent))
                favoriteView.visibility = View.VISIBLE
            }
            focused -> {
                favoriteView.setText(R.string.star_empty)
                favoriteView.setTextColor(NyotaTheme.color(context, R.color.nyota_text_muted))
                favoriteView.visibility = View.VISIBLE
            }
            else -> favoriteView.visibility = View.GONE
        }
        if (label.isNotEmpty()) contentDescription = contentDescriptionFor()
    }

    private fun contentDescriptionFor(): String = if (isFavourite) {
        context.getString(R.string.app_favourite_description, label)
    } else {
        context.getString(R.string.app_not_favourite_description, label)
    }

    private fun tileBackground(focused: Boolean): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(
                NyotaTheme.color(
                    context,
                    if (focused) R.color.nyota_surface_focused else R.color.nyota_surface
                )
            )
            setStroke(
                dp(if (focused) 2 else 1),
                NyotaTheme.color(
                    context,
                    if (focused) R.color.nyota_accent else R.color.nyota_outline
                )
            )
        }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
