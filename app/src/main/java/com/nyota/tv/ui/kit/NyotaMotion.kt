package com.nyota.tv.ui.kit

import android.graphics.drawable.Animatable
import android.content.Context
import android.provider.Settings
import android.view.ViewGroup
import android.widget.ImageView
import com.nyota.tv.R

/**
 * Subtle brand-star pulse for meaningful waiting states only. Honours the system animator
 * duration scale: when animations are disabled a static star is shown.
 */
class NyotaProgressStar(context: Context) : ImageView(context) {

    init {
        layoutParams = ViewGroup.LayoutParams(NyotaTheme.dp(context, 40), NyotaTheme.dp(context, 40))
        scaleType = ImageView.ScaleType.FIT_CENTER
        contentDescription = context.getString(R.string.loading)
        visibility = GONE
        setImageResource(R.drawable.nyota_star_mark)
    }

    fun setRunning(running: Boolean) {
        if (!running) {
            stopAnimation()
            visibility = GONE
            return
        }
        visibility = VISIBLE
        if (!animationsEnabled()) {
            stopAnimation()
            setImageResource(R.drawable.nyota_star_mark)
            return
        }
        setImageResource(R.drawable.nyota_star_pulse)
        (drawable as? Animatable)?.start()
    }

    private fun stopAnimation() {
        (drawable as? Animatable)?.stop()
    }

    private fun animationsEnabled(): Boolean =
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) != 0f

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }
}
