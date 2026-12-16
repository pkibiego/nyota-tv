package com.nyota.tv.dream

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import com.nyota.tv.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/**
 * The Nyota night sky: a slow starfield, one wandering gold star, an occasional shooting star
 * and a quiet clock that changes place every few minutes so no pixel stays lit.
 *
 * Calm by design (see DESIGN.md): no network, no data, nothing that competes for attention.
 * When the system animator duration scale is 0 the sky is drawn still and only the clock moves.
 *
 * Draw path is allocation-free; all paints, paths and shaders are built in [onSizeChanged].
 */
class NyotaSkyView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val rng = Random()
    private val stars = SkyModel.generateStars(STAR_COUNT, rng.nextLong())

    private val background = context.getColor(R.color.nyota_background)
    private val accent = context.getColor(R.color.nyota_accent)
    private val textPrimary = context.getColor(R.color.nyota_text_primary)
    private val textSecondary = context.getColor(R.color.nyota_text_secondary)

    private val coolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textPrimary }
    private val warmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HERO_CORE }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textPrimary }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textPrimary
        textAlign = Paint.Align.CENTER
        textSize = sp(TIME_SP)
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textSecondary
        textAlign = Paint.Align.CENTER
        textSize = sp(DATE_SP)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    private val starPath = Path()
    private val corePath = Path()
    private var glowRadius = 0f

    private var startUptime = 0L
    private var animate = true

    // Clock state.
    private var timeText = ""
    private var dateText = ""
    private var shownMinute = -1L
    private var anchorX = 0.5f
    private var anchorY = 0.5f
    private var minutesSinceMove = 0
    private var fadeStart = -1L
    private var swapped = true
    private var pendingMinute = -1L

    // Shooting star state.
    private var shootStart = -1L
    private var nextShoot = 0L
    private var shootX = 0f
    private var shootY = 0f
    private var shootDx = 0f
    private var shootDy = 0f

    private val timeFormat24 = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val timeFormat12 = SimpleDateFormat("h:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat(
        DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"),
        Locale.getDefault()
    )
    private val scratchDate = Date()

    init {
        setBackgroundColor(background)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startUptime = SystemClock.uptimeMillis()
        animate = animationsEnabled()
        nextShoot = startUptime + SHOOT_MIN_GAP_MS + rng.nextInt(SHOOT_JITTER_MS)
        val first = SkyModel.nextAnchor(0.5f, 0.5f, rng)
        anchorX = first[0]
        anchorY = first[1]
        refreshClockText(System.currentTimeMillis())
        shownMinute = minuteOf(System.currentTimeMillis())
        swapped = true
        fadeStart = -1L
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val heroSize = dp(HERO_DP)
        glowRadius = heroSize * 2.4f
        glowPaint.shader = RadialGradient(
            0f, 0f, glowRadius,
            intArrayOf(withAlpha(accent, 0x55), withAlpha(accent, 0x00)),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        buildStar(starPath, heroSize, 1f)
        buildStar(corePath, heroSize, 0.16f)
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val elapsed = if (animate) now - startUptime else 0L
        val w = width.toFloat()
        val h = height.toFloat()

        drawStars(canvas, elapsed, w, h)
        drawHero(canvas, elapsed, w, h)
        if (animate) drawShootingStar(canvas, now)
        drawClock(canvas, now, w, h)

        // ~30 fps while animating; a slow tick is enough for a still sky and the clock fade.
        postInvalidateDelayed(if (animate || fadeStart >= 0L) FRAME_MS else IDLE_MS)
    }

    private fun drawStars(canvas: Canvas, elapsed: Long, w: Float, h: Float) {
        for (star in stars) {
            val paint = if (star.warm) warmPaint else coolPaint
            paint.alpha = (SkyModel.starAlpha(star, elapsed) * 255f).toInt()
            canvas.drawCircle(
                SkyModel.starX(star, elapsed) * w,
                star.y * h,
                star.radiusDp * density,
                paint
            )
        }
    }

    private fun drawHero(canvas: Canvas, elapsed: Long, w: Float, h: Float) {
        val x = SkyModel.heroX(elapsed) * w
        val y = SkyModel.heroY(elapsed) * h
        val scale = SkyModel.heroScale(elapsed)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale)
        canvas.drawCircle(0f, 0f, glowRadius, glowPaint)
        heroPaint.alpha = HERO_ALPHA
        canvas.drawPath(starPath, heroPaint)
        canvas.drawPath(corePath, corePaint)
        canvas.restore()
    }

    private fun drawShootingStar(canvas: Canvas, now: Long) {
        if (shootStart < 0L) {
            if (now >= nextShoot) startShootingStar(now)
            return
        }
        val t = (now - shootStart).toFloat() / SHOOT_DURATION_MS
        if (t >= 1f) {
            shootStart = -1L
            nextShoot = now + SHOOT_MIN_GAP_MS + rng.nextInt(SHOOT_JITTER_MS)
            return
        }
        // Ease-out head position; tail is a short fading run of dots behind it.
        val head = 1f - (1f - t) * (1f - t)
        val fade = 1f - t
        for (i in 0 until TRAIL_DOTS) {
            val lag = (head - i * TRAIL_STEP).coerceAtLeast(0f)
            val px = shootX + shootDx * lag
            val py = shootY + shootDy * lag
            val a = fade * (1f - i.toFloat() / TRAIL_DOTS) * 0.85f
            trailPaint.alpha = (a * 255f).toInt()
            canvas.drawCircle(px, py, dp(2.2f) * (1f - i.toFloat() / TRAIL_DOTS), trailPaint)
        }
    }

    private fun startShootingStar(now: Long) {
        val w = width.toFloat()
        val h = height.toFloat()
        // Start in the upper right and travel down-left at a shallow angle.
        val angle = Math.toRadians(20.0 + rng.nextInt(20))
        val length = w * 0.22f
        shootX = w * (0.55f + rng.nextFloat() * 0.4f)
        shootY = h * (0.05f + rng.nextFloat() * 0.3f)
        shootDx = -(cos(angle) * length).toFloat()
        shootDy = (sin(angle) * length).toFloat()
        shootStart = now
    }

    private fun drawClock(canvas: Canvas, now: Long, w: Float, h: Float) {
        val wall = System.currentTimeMillis()
        val minute = minuteOf(wall)

        if (fadeStart < 0L && minute != shownMinute) {
            pendingMinute = minute
            if (animate) {
                fadeStart = now
                swapped = false
            } else {
                applyClockChange(wall, minute)
            }
        }

        var alpha = 1f
        if (fadeStart >= 0L) {
            val progress = (now - fadeStart).toFloat() / CLOCK_FADE_MS
            if (!swapped && SkyModel.clockSwapDue(progress)) {
                applyClockChange(wall, pendingMinute)
                swapped = true
            }
            if (progress >= 1f) fadeStart = -1L
            alpha = SkyModel.clockAlpha(progress)
        }

        val halfWidth = maxOf(timePaint.measureText(timeText), datePaint.measureText(dateText)) / 2f
        val margin = dp(CLOCK_EDGE_DP)
        val cx = (anchorX * w).coerceIn(halfWidth + margin, w - halfWidth - margin)
        val cy = anchorY * h

        timePaint.alpha = (alpha * 0.92f * 255f).toInt()
        datePaint.alpha = (alpha * 255f).toInt()
        canvas.drawText(timeText, cx, cy, timePaint)
        canvas.drawText(dateText, cx, cy + datePaint.textSize * 1.7f, datePaint)
    }

    private fun applyClockChange(wall: Long, minute: Long) {
        minutesSinceMove += 1
        if (minutesSinceMove >= SkyModel.RELOCATE_EVERY_MINUTES) {
            minutesSinceMove = 0
            val next = SkyModel.nextAnchor(anchorX, anchorY, rng)
            anchorX = next[0]
            anchorY = next[1]
        }
        refreshClockText(wall)
        shownMinute = minute
    }

    private fun refreshClockText(wall: Long) {
        scratchDate.time = wall
        val twentyFour = DateFormat.is24HourFormat(context)
        timeText = (if (twentyFour) timeFormat24 else timeFormat12).format(scratchDate)
        dateText = dateFormat.format(scratchDate)
    }

    private fun minuteOf(wall: Long): Long = wall / 60_000L

    private fun buildStar(path: Path, size: Float, innerScale: Float) {
        // The brand four-point star (nyota_star_mark.xml, viewport 128, centred on 64,64),
        // rescaled so the full mark spans [size] and centred on the origin.
        val s = size / 96f * innerScale
        val pts = floatArrayOf(
            0f, -48f, 11f, -11f, 48f, 0f, 11f, 11f,
            0f, 48f, -11f, 11f, -48f, 0f, -11f, -11f
        )
        path.reset()
        path.moveTo(pts[0] * s, pts[1] * s)
        var i = 2
        while (i < pts.size) {
            path.lineTo(pts[i] * s, pts[i + 1] * s)
            i += 2
        }
        path.close()
    }

    private fun animationsEnabled(): Boolean =
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) != 0f

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun dp(value: Float): Float = value * density

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            value,
            resources.displayMetrics
        )

    private companion object {
        const val STAR_COUNT = 90
        const val HERO_DP = 44f
        const val HERO_ALPHA = 235
        val HERO_CORE: Int = Color.parseColor("#FFF2C9")
        const val TIME_SP = 72f
        const val DATE_SP = 20f
        const val CLOCK_EDGE_DP = 48f
        const val CLOCK_FADE_MS = 2_400L
        const val FRAME_MS = 33L
        const val IDLE_MS = 1_000L
        const val SHOOT_MIN_GAP_MS = 25_000L
        const val SHOOT_JITTER_MS = 25_000
        const val SHOOT_DURATION_MS = 1_400f
        const val TRAIL_DOTS = 9
        const val TRAIL_STEP = 0.035f
    }
}
