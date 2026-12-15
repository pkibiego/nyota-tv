package com.nyota.tv.ui.kit

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import com.nyota.tv.R

/**
 * Wallpaper + dark scrim + content host. The scrim keeps every screen readable regardless of
 * where the wallpaper's bright star or gold swoop lands.
 */
class NyotaBackdrop(context: Context) : FrameLayout(context) {

    private val contentHost = FrameLayout(context)

    init {
        addView(
            ImageView(context).apply {
                setImageResource(R.drawable.nyota_wallpaper)
                scaleType = ImageView.ScaleType.CENTER_CROP
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        addView(
            View(context).apply {
                setBackgroundResource(R.drawable.nyota_scrim)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        addView(
            contentHost,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }

    fun setContent(view: View) {
        contentHost.removeAllViews()
        contentHost.addView(
            view,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }
}
