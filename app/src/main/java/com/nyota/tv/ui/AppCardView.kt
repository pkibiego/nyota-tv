package com.nyota.tv.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nyota.tv.R
import com.nyota.tv.data.AppInfo
import com.nyota.tv.ui.kit.NyotaTheme

/**
 * 16:9 Home row card with an optional banner, label below the card, favourite star badge
 * and animated focus treatment. All drawables and the interpolator are preallocated so
 * focus changes do not allocate in the UI path.
 */
class AppCardView(context: Context) : LinearLayout(context) {

    var onLaunch: (() -> Unit)? = null
    var onToggleFavourite: (() -> Unit)? = null
    var onFocusChanged: ((AppCardView, Boolean) -> Unit)? = null
    var onDpadUp: (() -> Unit)? = null
    var onDpadDown: (() -> Unit)? = null
    var blockDpadLeft: Boolean = false

    private val normalBackground = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(NyotaTheme.color(context, R.color.nyota_surface_elevated))
        setStroke(dp(1), NyotaTheme.color(context, R.color.nyota_outline))
    }
    private val decelerate = DecelerateInterpolator()
    private val cardWrapper = FrameLayout(context)
    private val cardFrame = FrameLayout(context)
    private val focusRing = FocusRingView(context)
    private val labelMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val labelBold = Typeface.create("sans-serif-medium", Typeface.BOLD)
    private val bannerView = ImageView(context)
    private val iconView = ImageView(context)
    private val badge = FrameLayout(context)
    private val starView = ImageView(context)
    private val hintBadge = LinearLayout(context)
    private val hintStarView = ImageView(context)
    private val hintTextView = TextView(context)
    private val labelView = TextView(context)
    private var cardWidthPx = 0
    private var isFavourite = false
    private val longPressHandler = Handler(Looper.getMainLooper())
    private var longPressFired = false
    private val longPressRunnable = Runnable {
        longPressFired = true
        onToggleFavourite?.invoke()
    }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        isFocusable = true
        isFocusableInTouchMode = true

        cardFrame.apply {
            clipChildren = true
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(12).toFloat())
                }
            }
            background = normalBackground
        }
        bannerView.scaleType = ImageView.ScaleType.CENTER_CROP
        cardFrame.addView(
            bannerView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        iconView.scaleType = ImageView.ScaleType.FIT_CENTER
        cardFrame.addView(
            iconView,
            FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER)
        )

        val scrim = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor((0x99 shl 24) or (NyotaTheme.color(context, R.color.nyota_background) and 0x00FFFFFF))
        }
        badge.apply {
            background = scrim
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        starView.apply {
            setImageResource(R.drawable.ic_star_filled)
            setColorFilter(NyotaTheme.color(context, R.color.nyota_accent))
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        badge.addView(starView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        cardFrame.addView(
            badge,
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(8)
                rightMargin = dp(8)
            }
        )

        hintBadge.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor((0x99 shl 24) or (NyotaTheme.color(context, R.color.nyota_background) and 0x00FFFFFF))
            }
            hintStarView.apply {
                setImageResource(R.drawable.ic_star_outline)
                setColorFilter(NyotaTheme.color(context, R.color.nyota_text_secondary))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(hintStarView, LayoutParams(dp(16), dp(16)))
            hintTextView.apply {
                text = context.getString(R.string.key_hold_ok)
                NyotaTheme.styleText(this, NyotaTheme.Type.CAPTION, R.color.nyota_text_primary)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                includeFontPadding = false
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(hintTextView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(6)
            })
            visibility = GONE
        }
        cardFrame.addView(
            hintBadge,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(8)
                rightMargin = dp(8)
            }
        )

        cardWrapper.apply {
            clipChildren = false
            clipToPadding = false
            addView(cardFrame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(focusRing, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        addView(cardWrapper, LayoutParams(LayoutParams.MATCH_PARENT, 0))

        labelView.apply {
            NyotaTheme.styleText(this, NyotaTheme.Type.BUTTON, R.color.nyota_text_secondary)
            typeface = labelMedium
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            includeFontPadding = false
        }
        addView(labelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })

        setCardWidthPx(dp(320))
        setOnClickListener { onLaunch?.invoke() }
        setOnLongClickListener {
            val toggle = onToggleFavourite
            if (toggle != null) {
                toggle()
                true
            } else {
                false
            }
        }
        setOnKeyListener { _, keyCode, event ->
            val isOk = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                keyCode == KeyEvent.KEYCODE_ENTER ||
                keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (isOk) {
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> {
                        if (event.repeatCount == 0) {
                            longPressFired = false
                            longPressHandler.removeCallbacks(longPressRunnable)
                            val timeout = maxOf(
                                500L,
                                ViewConfiguration.getLongPressTimeout().toLong()
                            )
                            longPressHandler.postDelayed(longPressRunnable, timeout)
                        }
                        return@setOnKeyListener true
                    }
                    KeyEvent.ACTION_UP -> {
                        longPressHandler.removeCallbacks(longPressRunnable)
                        if (!longPressFired) onLaunch?.invoke()
                        longPressFired = false
                        return@setOnKeyListener true
                    }
                }
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && blockDpadLeft) {
                return@setOnKeyListener event.action == KeyEvent.ACTION_DOWN ||
                    event.action == KeyEvent.ACTION_UP
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP && onDpadUp != null) {
                if (event.action == KeyEvent.ACTION_DOWN) onDpadUp?.invoke()
                return@setOnKeyListener event.action == KeyEvent.ACTION_DOWN ||
                    event.action == KeyEvent.ACTION_UP
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && onDpadDown != null) {
                if (event.action == KeyEvent.ACTION_DOWN) onDpadDown?.invoke()
                return@setOnKeyListener event.action == KeyEvent.ACTION_DOWN ||
                    event.action == KeyEvent.ACTION_UP
            }
            if (event.action != KeyEvent.ACTION_UP) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_Y -> {
                    onToggleFavourite?.invoke()
                    true
                }
                else -> false
            }
        }
        setOnFocusChangeListener { _, hasFocus -> applyFocus(hasFocus, animate = true) }
    }

    fun setCardWidthPx(widthPx: Int) {
        if (widthPx <= 0 || widthPx == cardWidthPx) return
        cardWidthPx = widthPx
        val height = LauncherLayout.homeRowCardHeightPx(widthPx)
        val wrapperParams = cardWrapper.layoutParams
            ?: LayoutParams(LayoutParams.MATCH_PARENT, height)
        wrapperParams.width = LayoutParams.MATCH_PARENT
        wrapperParams.height = height
        cardWrapper.layoutParams = wrapperParams
    }

    fun bind(app: AppInfo, favourite: Boolean) {
        tag = app.packageName
        labelView.text = app.label
        val banner = app.banner
        if (banner != null) {
            bannerView.setImageDrawable(banner)
            bannerView.visibility = VISIBLE
            iconView.visibility = GONE
        } else {
            bannerView.setImageDrawable(null)
            bannerView.visibility = GONE
            iconView.setImageDrawable(app.icon)
            iconView.visibility = VISIBLE
        }
        isFavourite = favourite
        updateBadgeState(isFocused)
        contentDescription = if (favourite) {
            context.getString(R.string.app_favourite_description, app.label)
        } else {
            context.getString(R.string.app_not_favourite_description, app.label)
        }
    }

    private fun updateBadgeState(focused: Boolean) {
        when {
            isFavourite -> {
                badge.visibility = VISIBLE
                hintBadge.visibility = GONE
            }
            focused -> {
                badge.visibility = GONE
                hintBadge.visibility = VISIBLE
            }
            else -> {
                badge.visibility = GONE
                hintBadge.visibility = GONE
            }
        }
    }

    private fun applyFocus(focused: Boolean, animate: Boolean) {
        focusRing.setFocused(focused)
        updateBadgeState(focused)
        labelView.setTextColor(
            NyotaTheme.color(
                context,
                if (focused) R.color.nyota_accent else R.color.nyota_text_secondary
            )
        )
        labelView.typeface = if (focused) labelBold else labelMedium
        val scale = if (focused) 1.08f else 1f
        val elevation = if (focused) dp(12).toFloat() else 0f
        if (animate && ValueAnimator.areAnimatorsEnabled()) {
            cardWrapper.animate()
                .scaleX(scale)
                .scaleY(scale)
                .setDuration(if (focused) 120L else 90L)
                .setInterpolator(decelerate)
                .start()
            cardWrapper.elevation = elevation
        } else {
            cardWrapper.animate().cancel()
            cardWrapper.scaleX = scale
            cardWrapper.scaleY = scale
            cardWrapper.elevation = elevation
        }
        onFocusChanged?.invoke(this, focused)
    }

    override fun onDetachedFromWindow() {
        longPressHandler.removeCallbacks(longPressRunnable)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int): Int = NyotaTheme.dp(context, value)
}
