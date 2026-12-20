package com.nyota.tv.dream

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import com.nyota.tv.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Nyota night sky: a slow starfield, one wandering gold star, shooting stars and a quiet clock
 * that drifts on its own slow path so no pixel stays lit.
 *
 * Two playful events break the calm. Every minute a smiley moon pops up in a free spot, sticks its
 * tongue out and pops away. On the hour a black hole opens, swallows everything on screen, closes,
 * and a white hole on the far side spits it all back out.
 *
 * No network, no data (see DESIGN.md). When the system animator duration scale is 0 the sky is drawn
 * still, the moon and the holes are skipped, and only the clock moves (without a fade).
 *
 * Draw path is allocation-free; all paints, paths, shaders and the moon sprite are built in
 * [onSizeChanged].
 */
class NyotaSkyView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val rng = Random()
    private val stars = SkyModel.generateStars(STAR_COUNT, rng.nextLong())
    private val starSwallowDelay = FloatArray(STAR_COUNT)
    private val starSpitDelay = FloatArray(STAR_COUNT)

    private val background = context.getColor(R.color.nyota_background)
    private val accent = context.getColor(R.color.nyota_accent)
    private val textPrimary = context.getColor(R.color.nyota_text_primary)
    private val textSecondary = context.getColor(R.color.nyota_text_secondary)
    private val outline = context.getColor(R.color.nyota_outline)
    private val tongueColor = context.getColor(R.color.nyota_moon_tongue)
    private val tongueShade = context.getColor(R.color.nyota_moon_tongue_shade)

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

    // Shared by the moon and the holes. Always set shader/colour/width before use.
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val oval = RectF()

    private val starPath = Path()
    private val corePath = Path()
    private var glowRadius = 0f

    private var startUptime = 0L
    private var animate = true

    // Clock state. The group drifts on its own path (SkyModel.clockX/Y); the text changes each minute.
    private val clockPhaseX = rng.nextFloat() * TWO_PI
    private val clockPhaseY = rng.nextFloat() * TWO_PI
    private var timeText = ""
    private var dateText = ""
    private var shownMinute = -1L
    private var fadeStart = -1L
    private var swapped = true
    private var pendingMinute = -1L
    private var clockCx = 0f
    private var clockCy = 0f
    private var clockLeft = 0f
    private var clockTop = 0f
    private var clockRight = 0f
    private var clockBottom = 0f

    // Shooting stars.
    private val shoots = Array(SkyModel.SHOOT_SLOTS) { SkyModel.Shoot() }
    private var nextShoot = 0L

    // Minute events.
    private val calendar = Calendar.getInstance()
    private var lastWallMinute = 0L

    // Smiley moon.
    private var moonActive = false
    private var moonStart = 0L
    private var moonX = 0f
    private var moonY = 0f
    private var moonR = 0f
    private var tongueLen = 0f
    private val moonSpot = FloatArray(2)
    private var moonSprite: Bitmap? = null
    private var moonHalo: Shader? = null
    private val moonDst = RectF()
    private val smilePath = Path()
    private val tonguePath = Path()

    // Black hole and white hole (hourly). holeStart < 0 means no event is running.
    private var holeStart = -1L
    private var spitReady = false
    private val holeSpots = FloatArray(4)
    private var bhX = 0f
    private var bhY = 0f
    private var whX = 0f
    private var whY = 0f
    private var bhR = 0f
    private var whR = 0f
    private var heroSwallow = 0f
    private var heroSpit = 0f
    private var clockSwallow = 0f
    private var clockSpit = 0f
    private val warp = SkyModel.Warp()
    private val rayPath = Path()
    private var bhHalo: Shader? = null
    private var bhDisk: Shader? = null
    private var bhRing: Shader? = null
    private var whHalo: Shader? = null
    private var whRays: Shader? = null
    private var whCore: Shader? = null

    // Orbiting specks in the black hole's disc: radius (in hole radii), angle, speed, size.
    private val diskR = FloatArray(DISK_SPECKS)
    private val diskA = FloatArray(DISK_SPECKS)
    private val diskW = FloatArray(DISK_SPECKS)
    private val diskS = FloatArray(DISK_SPECKS)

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
        val specks = Random(77L)
        for (i in 0 until DISK_SPECKS) {
            val r = 1.25f + Math.pow(specks.nextFloat().toDouble(), 1.4).toFloat() * 2.1f
            diskR[i] = r
            diskA[i] = specks.nextFloat() * TWO_PI
            diskW[i] = 2.4f / Math.pow(r.toDouble(), 1.5).toFloat()
            diskS[i] = 0.6f + specks.nextFloat() * 1.2f
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startUptime = SystemClock.uptimeMillis()
        animate = animationsEnabled()
        nextShoot = startUptime + 2_500L + rng.nextInt(2_000)
        val wall = System.currentTimeMillis()
        refreshClockText(wall)
        shownMinute = minuteOf(wall)
        lastWallMinute = minuteOf(wall)
        swapped = true
        fadeStart = -1L
        moonActive = false
        holeStart = -1L
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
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
        buildMoon()
        buildHoles(h.toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val elapsed = if (animate) now - startUptime else 0L
        // The clock never stops drifting, even with animations off: it is the burn-in guard.
        val clockElapsed = now - startUptime
        val w = width.toFloat()
        val h = height.toFloat()

        if (animate) updateEvents(now, elapsed, w, h)
        val holeMs = if (holeStart >= 0L) now - holeStart else -1L

        drawStars(canvas, elapsed, holeMs, w, h)
        drawHero(canvas, elapsed, holeMs, w, h)
        if (animate) drawShootingStars(canvas, now)
        drawClock(canvas, now, clockElapsed, holeMs, w, h)
        if (animate) {
            drawMoon(canvas, now)
            drawHoles(canvas, holeMs)
        }

        // ~30 fps while animating; a slow tick is enough for a still sky and the clock fade.
        postInvalidateDelayed(if (animate || fadeStart >= 0L) FRAME_MS else IDLE_MS)
    }

    // ---------------------------------------------------------------------------------------
    // Events: the minute tick, the shooting star scheduler and the end of the hole.
    // ---------------------------------------------------------------------------------------

    private fun updateEvents(now: Long, elapsed: Long, w: Float, h: Float) {
        val wall = System.currentTimeMillis()
        val minute = minuteOf(wall)
        if (minute != lastWallMinute) {
            lastWallMinute = minute
            calendar.timeInMillis = wall
            when (SkyModel.eventForMinute(calendar.get(Calendar.MINUTE))) {
                SkyModel.MinuteEvent.HOLE -> startHole(now, elapsed, w, h, minute)
                SkyModel.MinuteEvent.MOON -> if (holeStart < 0L) startMoon(now, elapsed, w, h)
            }
        }

        if (holeStart >= 0L) {
            val e = now - holeStart
            if (e >= SkyModel.HOLE_SP_START_MS && !spitReady) prepareSpit(elapsed, w, h)
            if (e >= SkyModel.HOLE_TOTAL_MS) {
                holeStart = -1L
                nextShoot = now + 4_000L
            }
        }

        if (moonActive && now - moonStart >= SkyModel.MOON_LIFE_MS) moonActive = false

        // No new streaks while the hole is running.
        if (holeStart < 0L && now >= nextShoot) {
            launchShoot(now, w, h)
            if (rng.nextFloat() < SkyModel.SHOOT_PAIR_CHANCE) {
                launchShoot(now + 250L + rng.nextInt(350), w, h)
            }
            nextShoot = now + SkyModel.nextShootGapMs(rng)
        }
    }

    private fun launchShoot(startMs: Long, w: Float, h: Float) {
        for (i in shoots.indices) {
            if (!shoots[i].active) {
                SkyModel.launchShoot(shoots[i], w, h, startMs, rng)
                return
            }
        }
    }

    private fun startMoon(now: Long, elapsed: Long, w: Float, h: Float) {
        SkyModel.pickMoonSpot(
            rng, w, h, moonR,
            clockLeft, clockTop, clockRight, clockBottom,
            SkyModel.heroX(elapsed) * w, SkyModel.heroY(elapsed) * h,
            moonSpot
        )
        moonX = moonSpot[0]
        moonY = moonSpot[1]
        moonStart = now
        moonActive = true
    }

    private fun startHole(now: Long, elapsed: Long, w: Float, h: Float, minute: Long) {
        if (holeStart >= 0L) return
        SkyModel.pickHoleSpots(rng, holeSpots)
        bhX = holeSpots[0] * w
        bhY = holeSpots[1] * h
        whX = holeSpots[2] * w
        whY = holeSpots[3] * h
        holeStart = now
        spitReady = false
        moonActive = false
        val diag = hypot(w, h)
        for (i in stars.indices) {
            val star = stars[i]
            starSwallowDelay[i] = SkyModel.holeDelayMs(
                hypot(SkyModel.starX(star, elapsed) * w - bhX, star.y * h - bhY), diag, rng.nextFloat()
            )
        }
        heroSwallow = SkyModel.holeDelayMs(
            hypot(SkyModel.heroX(elapsed) * w - bhX, SkyModel.heroY(elapsed) * h - bhY), diag, rng.nextFloat()
        )
        clockSwallow = SkyModel.holeDelayMs(hypot(clockCx - bhX, clockCy - bhY), diag, rng.nextFloat())
        // The new hour shows straight away; no dissolve while the clock is on its way in.
        fadeStart = -1L
        swapped = true
        refreshClockText(System.currentTimeMillis())
        shownMinute = minute
    }

    private fun prepareSpit(elapsed: Long, w: Float, h: Float) {
        spitReady = true
        val diag = hypot(w, h)
        for (i in stars.indices) {
            val star = stars[i]
            starSpitDelay[i] = SkyModel.holeDelayMs(
                hypot(SkyModel.starX(star, elapsed) * w - whX, star.y * h - whY), diag, rng.nextFloat()
            )
        }
        heroSpit = SkyModel.holeDelayMs(
            hypot(SkyModel.heroX(elapsed) * w - whX, SkyModel.heroY(elapsed) * h - whY), diag, rng.nextFloat()
        )
        clockSpit = SkyModel.holeDelayMs(hypot(clockCx - whX, clockCy - whY), diag, rng.nextFloat())
    }

    /** Fills [warp] for an item whose home is (x, y), using whichever hole is in charge. */
    private fun placeWarp(x: Float, y: Float, f: Float, holeMs: Long) {
        val spit = SkyModel.isSpitting(holeMs)
        SkyModel.warp(
            warp, x, y, f,
            if (spit) whX else bhX, if (spit) whY else bhY,
            if (spit) -1f else 1f
        )
    }

    // ---------------------------------------------------------------------------------------
    // Sky.
    // ---------------------------------------------------------------------------------------

    private fun drawStars(canvas: Canvas, elapsed: Long, holeMs: Long, w: Float, h: Float) {
        for (i in stars.indices) {
            val star = stars[i]
            val paint = if (star.warm) warmPaint else coolPaint
            val alpha = SkyModel.starAlpha(star, elapsed)
            val x = SkyModel.starX(star, elapsed) * w
            val y = star.y * h
            val r = star.radiusDp * density
            val f = if (holeMs >= 0L) SkyModel.holeFactor(holeMs, starSwallowDelay[i], starSpitDelay[i]) else 0f
            if (f <= 0f) {
                paint.alpha = (alpha * 255f).toInt()
                canvas.drawCircle(x, y, r, paint)
            } else if (f < 1f) {
                placeWarp(x, y, f, holeMs)
                paint.alpha = (alpha * warp.alpha * 255f).toInt()
                // Near the hole a dot is pulled into a streak along the line to the hole.
                val rx = max(0.1f, r * warp.scale * (1f + (warp.stretch - 1f) * 3.5f))
                val ry = max(0.1f, r * warp.scale / sqrt(warp.stretch))
                canvas.save()
                canvas.translate(warp.x, warp.y)
                canvas.rotate(deg(warp.theta))
                oval.set(-rx, -ry, rx, ry)
                canvas.drawOval(oval, paint)
                canvas.restore()
            }
        }
    }

    private fun drawHero(canvas: Canvas, elapsed: Long, holeMs: Long, w: Float, h: Float) {
        val x = SkyModel.heroX(elapsed) * w
        val y = SkyModel.heroY(elapsed) * h
        var scale = SkyModel.heroScale(elapsed)
        var alpha = 1f
        val f = if (holeMs >= 0L) SkyModel.holeFactor(holeMs, heroSwallow, heroSpit) else 0f
        if (f >= 1f) return
        canvas.save()
        if (f > 0f) {
            placeWarp(x, y, f, holeMs)
            canvas.translate(warp.x, warp.y)
            canvas.rotate(deg(warp.rotation))
            canvas.rotate(deg(warp.theta0))
            canvas.scale(warp.stretch, 1f / sqrt(warp.stretch))
            canvas.rotate(-deg(warp.theta0))
            scale *= warp.scale
            alpha = warp.alpha
        } else {
            canvas.translate(x, y)
        }
        canvas.scale(scale, scale)
        glowPaint.alpha = (alpha * 255f).toInt()
        canvas.drawCircle(0f, 0f, glowRadius, glowPaint)
        heroPaint.alpha = (HERO_ALPHA * alpha).toInt()
        canvas.drawPath(starPath, heroPaint)
        corePaint.alpha = (alpha * 255f).toInt()
        canvas.drawPath(corePath, corePaint)
        canvas.restore()
    }

    private fun drawShootingStars(canvas: Canvas, now: Long) {
        for (i in shoots.indices) {
            val s = shoots[i]
            if (!s.active || now < s.startMs) continue
            val t = (now - s.startMs).toFloat() / s.durationMs
            if (t >= 1f) {
                s.active = false
                continue
            }
            // Ease-out head position; tail is a short fading run of dots behind it.
            val head = SkyModel.shootHead(t)
            val fade = 1f - t
            for (k in 0 until TRAIL_DOTS) {
                val lag = (head - k * TRAIL_STEP).coerceAtLeast(0f)
                val a = fade * (1f - k.toFloat() / TRAIL_DOTS) * 0.85f
                trailPaint.alpha = (a * 255f).toInt()
                canvas.drawCircle(
                    s.x + s.dx * lag,
                    s.y + s.dy * lag,
                    dp(2.2f) * (1f - k.toFloat() / TRAIL_DOTS),
                    trailPaint
                )
            }
        }
    }

    private fun drawClock(canvas: Canvas, now: Long, clockElapsed: Long, holeMs: Long, w: Float, h: Float) {
        val wall = System.currentTimeMillis()
        val minute = minuteOf(wall)

        if (fadeStart < 0L && holeMs < 0L && minute != shownMinute) {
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
        val cx = (SkyModel.clockX(clockElapsed, clockPhaseX) * w).coerceIn(halfWidth + margin, w - halfWidth - margin)
        val cy = SkyModel.clockY(clockElapsed, clockPhaseY) * h
        clockCx = cx
        clockCy = cy
        // The box the moon keeps clear of.
        clockLeft = cx - halfWidth
        clockRight = cx + halfWidth
        clockTop = cy - timePaint.textSize * 0.86f
        clockBottom = cy + datePaint.textSize * 1.7f + dp(6f)

        // The group turns about its middle, a little below the time's baseline.
        val offset = dp(CLOCK_GROUP_OFFSET_DP)
        val f = if (holeMs >= 0L) SkyModel.holeFactor(holeMs, clockSwallow, clockSpit) else 0f
        if (f >= 1f) return
        canvas.save()
        if (f > 0f) {
            placeWarp(cx, cy + offset, f, holeMs)
            canvas.translate(warp.x, warp.y)
            canvas.rotate(deg(warp.rotation))
            canvas.scale(warp.scale, warp.scale)
            alpha *= warp.alpha
        } else {
            canvas.translate(cx, cy + offset)
        }
        timePaint.alpha = (alpha * 0.92f * 255f).toInt()
        datePaint.alpha = (alpha * 255f).toInt()
        canvas.drawText(timeText, 0f, -offset, timePaint)
        canvas.drawText(dateText, 0f, -offset + datePaint.textSize * 1.7f, datePaint)
        canvas.restore()
    }

    private fun applyClockChange(wall: Long, minute: Long) {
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

    // ---------------------------------------------------------------------------------------
    // Smiley moon.
    // ---------------------------------------------------------------------------------------

    private fun drawMoon(canvas: Canvas, now: Long) {
        val sprite = moonSprite ?: return
        if (!moonActive) return
        val age = now - moonStart
        val r = moonR
        val scale = max(0.0001f, SkyModel.moonScale(age))
        val al = SkyModel.moonAlpha(age)

        canvas.save()
        canvas.translate(moonX, moonY + dp(SkyModel.moonBobDp(age)))
        canvas.rotate(deg(SkyModel.moonTilt(age)))
        canvas.scale(scale, scale)

        shade(fillPaint, moonHalo)
        fillPaint.alpha = (al * 255f).toInt()
        canvas.drawCircle(0f, 0f, r * 2.1f, fillPaint)
        bitmapPaint.alpha = (al * 255f).toInt()
        canvas.drawBitmap(sprite, null, moonDst, bitmapPaint)

        // Cheeks.
        solid(fillPaint, argb(0.28f * al, 232, 131, 139))
        canvas.drawCircle(-0.5f * r, 0.2f * r, 0.13f * r, fillPaint)
        canvas.drawCircle(0.5f * r, 0.2f * r, 0.13f * r, fillPaint)

        // Eyes, with one blink.
        val blink = SkyModel.moonBlink(age)
        solid(fillPaint, withAlpha(outline, (al * 255f).toInt()))
        drawEye(canvas, -0.3f * r, r, blink)
        drawEye(canvas, 0.3f * r, r, blink)
        if (blink > 0.5f) {
            solid(fillPaint, argb(0.9f * al, 255, 255, 255))
            canvas.drawCircle(-0.275f * r, -0.15f * r, 0.028f * r, fillPaint)
            canvas.drawCircle(0.325f * r, -0.15f * r, 0.028f * r, fillPaint)
        }

        // Smile.
        strokePaint.shader = null
        strokePaint.color = withAlpha(outline, (al * 255f).toInt())
        strokePaint.strokeWidth = 0.075f * r
        strokePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawPath(smilePath, strokePaint)

        // Tongue: pops out, wiggles, tucks back.
        val tongue = SkyModel.moonTongue(age)
        if (tongue > 0.02f) {
            canvas.save()
            canvas.translate(0.12f * r, 0.355f * r)
            canvas.rotate(deg(SkyModel.moonWiggle(age)))
            canvas.scale(1f, tongue)
            solid(fillPaint, withAlpha(tongueColor, (al * 255f).toInt()))
            canvas.drawPath(tonguePath, fillPaint)
            strokePaint.color = withAlpha(tongueShade, (al * 0.8f * 255f).toInt())
            strokePaint.strokeWidth = 0.03f * r
            canvas.drawLine(0f, 0.02f * r, 0f, tongueLen * 0.68f, strokePaint)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun drawEye(canvas: Canvas, cx: Float, r: Float, blink: Float) {
        oval.set(cx - 0.085f * r, -0.1f * r - 0.125f * r * blink, cx + 0.085f * r, -0.1f * r + 0.125f * r * blink)
        canvas.drawOval(oval, fillPaint)
    }

    private fun buildMoon() {
        val r = dp(SkyModel.MOON_RADIUS_DP)
        moonR = r
        tongueLen = 0.66f * r
        moonDst.set(-r, -r, r, r)

        moonSprite?.recycle()
        val side = (r * 2f).toInt().coerceAtLeast(16)
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        paintMoonSprite(Canvas(bitmap), side / 2f)
        moonSprite = bitmap

        moonHalo = RadialGradient(
            0f, 0f, r * 2.1f,
            intArrayOf(argb(0.16f, 245, 246, 248), argb(0.16f, 245, 246, 248), argb(0f, 245, 246, 248)),
            floatArrayOf(0f, 0.4286f, 1f),
            Shader.TileMode.CLAMP
        )

        smilePath.reset()
        smilePath.moveTo(-0.4f * r, 0.14f * r)
        smilePath.quadTo(0f, 0.62f * r, 0.4f * r, 0.14f * r)

        // Tongue hangs from the anchor point, round at the bottom, drawn at full length and scaled in y.
        val tw = 0.36f * r
        tonguePath.reset()
        tonguePath.moveTo(-tw / 2f, -0.03f * r)
        tonguePath.lineTo(-tw / 2f, tongueLen - tw / 2f)
        oval.set(-tw / 2f, tongueLen - tw, tw / 2f, tongueLen)
        tonguePath.arcTo(oval, 180f, -180f)
        tonguePath.lineTo(tw / 2f, -0.03f * r)
        tonguePath.close()
    }

    /** Draws the cratered moon disc, centred on (R, R) of [c]. One-off, so it may allocate. */
    private fun paintMoonSprite(c: Canvas, r: Float) {
        val rnd = Random(20261220L)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.translate(r, r)
        val clip = Path().apply { addCircle(0f, 0f, r, Path.Direction.CW) }
        c.save()
        c.clipPath(clip)

        p.shader = RadialGradient(
            -0.3f * r, -0.3f * r, 1.45f * r,
            intArrayOf(Color.parseColor("#FBFBF4"), Color.parseColor("#E1E5EC"), Color.parseColor("#A9B1C0")),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(0f, 0f, r, p)

        // Soft darker patches.
        for (i in 0 until 5) {
            val mx = (rnd.nextFloat() * 2f - 1f) * 0.7f * r
            val my = (rnd.nextFloat() * 2f - 1f) * 0.7f * r
            val mr = (0.3f + rnd.nextFloat() * 0.25f) * r
            p.shader = RadialGradient(
                mx, my, mr,
                intArrayOf(argb(0.30f, 120, 132, 154), argb(0f, 120, 132, 154)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            c.drawCircle(mx, my, mr, p)
        }

        // Craters, kept out of the face area (eyes, cheeks, mouth).
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val box = RectF()
        var placed = 0
        var tries = 0
        while (placed < 15 && tries < 200) {
            tries++
            val a = rnd.nextFloat() * TWO_PI
            val d = sqrt(rnd.nextFloat()) * 0.88f * r
            val cx = cos(a) * d
            val cy = sin(a) * d
            val cr = (0.05f + rnd.nextFloat() * 0.11f) * r
            if (Math.abs(cx) < 0.62f * r && cy > -0.36f * r && cy < 0.72f * r) continue
            p.shader = RadialGradient(
                cx, cy, cr,
                intArrayOf(argb(0.34f, 100, 112, 136), argb(0.12f, 100, 112, 136)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            c.drawCircle(cx, cy, cr, p)
            box.set(cx - cr, cy - cr, cx + cr, cy + cr)
            rim.strokeWidth = cr * 0.2f
            rim.color = argb(0.5f, 255, 255, 255)
            c.drawArc(box, 135f, 180f, false, rim)
            rim.color = argb(0.32f, 70, 82, 108)
            c.drawArc(box, -45f, 180f, false, rim)
            placed++
        }

        // Fine speckle.
        p.shader = null
        for (i in 0 until 280) {
            val a = rnd.nextFloat() * TWO_PI
            val d = sqrt(rnd.nextFloat()) * r
            val sr = (0.004f + rnd.nextFloat() * 0.01f) * r
            val light = rnd.nextFloat() < 0.5f
            p.color = argb(0.05f + rnd.nextFloat() * 0.08f, if (light) 255 else 80, if (light) 255 else 92, if (light) 255 else 116)
            c.drawCircle(cos(a) * d, sin(a) * d, sr, p)
        }

        // Limb darkening.
        p.shader = RadialGradient(
            0f, 0f, r,
            intArrayOf(argb(0f, 60, 70, 90), argb(0f, 60, 70, 90), argb(0.38f, 60, 70, 90)),
            floatArrayOf(0f, 0.68f, 1f), Shader.TileMode.CLAMP
        )
        c.drawCircle(0f, 0f, r, p)
        c.restore()
    }

    // ---------------------------------------------------------------------------------------
    // Black hole and white hole.
    // ---------------------------------------------------------------------------------------

    private fun drawHoles(canvas: Canvas, holeMs: Long) {
        if (holeMs < 0L) return
        val bs = SkyModel.blackHoleScale(holeMs)
        val ws = SkyModel.whiteHoleScale(holeMs)
        if (bs > 0.002f) drawBlackHole(canvas, bs, holeMs)
        if (holeMs >= SkyModel.HOLE_SW_END_MS && holeMs < SkyModel.HOLE_SW_END_MS + SkyModel.HOLE_BH_CLOSE_MS) {
            // A ring of gold rolls outwards as the black hole closes.
            val q = (holeMs - SkyModel.HOLE_SW_END_MS).toFloat() / SkyModel.HOLE_BH_CLOSE_MS
            strokePaint.shader = null
            strokePaint.color = argb((1f - q) * 0.45f, 245, 198, 91)
            strokePaint.strokeWidth = bhR * 0.08f
            canvas.drawCircle(bhX, bhY, bhR * (1f + 3.2f * SkyModel.easeOutCubic(q)), strokePaint)
        }
        if (ws > 0.002f) drawWhiteHole(canvas, ws, holeMs)
    }

    /** Dark disc, gold photon ring, and a tilted glowing disc with specks orbiting in it. */
    private fun drawBlackHole(canvas: Canvas, s: Float, holeMs: Long) {
        val r = bhR
        canvas.save()
        canvas.translate(bhX, bhY)
        canvas.scale(s, s)
        shade(fillPaint, bhHalo)
        canvas.drawCircle(0f, 0f, r * 4.4f, fillPaint)

        drawDiskHalf(canvas, true)
        drawSpecks(canvas, holeMs, false)
        solid(fillPaint, Color.BLACK)
        canvas.drawCircle(0f, 0f, r, fillPaint)
        shade(strokePaint, bhRing)
        strokePaint.strokeWidth = r * 0.09f
        canvas.drawCircle(0f, 0f, r * 1.05f, strokePaint)
        strokePaint.shader = null
        strokePaint.color = argb(0.10f, 245, 198, 91)
        strokePaint.strokeWidth = r * 0.25f
        canvas.drawCircle(0f, 0f, r * 1.22f, strokePaint)
        drawDiskHalf(canvas, false)
        drawSpecks(canvas, holeMs, true)
        canvas.restore()
    }

    /** The far half of the disc passes behind the hole, the near half in front of it. */
    private fun drawDiskHalf(canvas: Canvas, upper: Boolean) {
        val r = bhR
        canvas.save()
        canvas.clipRect(-r * 4f, if (upper) -r * 4f else 0f, r * 4f, if (upper) 0f else r * 4f)
        canvas.scale(1f, 0.24f)
        shade(fillPaint, bhDisk)
        canvas.drawCircle(0f, 0f, r * 3.4f, fillPaint)
        canvas.restore()
    }

    private fun drawSpecks(canvas: Canvas, holeMs: Long, front: Boolean) {
        val seconds = holeMs / 1000f
        fillPaint.shader = null
        for (j in 0 until DISK_SPECKS) {
            val ang = diskA[j] + diskW[j] * seconds
            val sn = sin(ang)
            if ((sn >= 0f) != front) continue
            val x = cos(ang) * diskR[j] * bhR
            val y = 0.24f * sn * diskR[j] * bhR
            val a = (0.3f + 0.55f * (0.5f - 0.5f * cos(ang))) * 0.9f
            fillPaint.color = withAlpha(if (diskR[j] < 1.8f) HERO_CORE else accent, (a * 255f).toInt())
            canvas.drawCircle(x, y, max(0.6f, diskS[j] * density * 0.9f), fillPaint)
        }
    }

    /** Bright core, slow rays and rings drifting outwards. */
    private fun drawWhiteHole(canvas: Canvas, s: Float, holeMs: Long) {
        val r = whR
        canvas.save()
        canvas.translate(whX, whY)
        canvas.scale(s, s)
        shade(fillPaint, whHalo)
        canvas.drawCircle(0f, 0f, r * 5f, fillPaint)

        strokePaint.shader = null
        strokePaint.strokeWidth = r * 0.06f
        for (i in 0 until 3) {
            val phase = holeMs * 0.0004f + i / 3f
            val ph = phase - kotlin.math.floor(phase)
            strokePaint.color = argb((1f - ph) * 0.32f, 220, 235, 255)
            canvas.drawCircle(0f, 0f, r * (1.1f + 3.2f * ph), strokePaint)
        }

        canvas.save()
        canvas.rotate(deg(holeMs / 6000f))
        shade(fillPaint, whRays)
        for (i in 0 until 12) {
            canvas.rotate(30f)
            val len = if (i % 2 == 1) 2.4f else 3.6f
            rayPath.reset()
            rayPath.moveTo(r * 0.9f, -r * 0.08f)
            rayPath.lineTo(r * len, 0f)
            rayPath.lineTo(r * 0.9f, r * 0.08f)
            rayPath.close()
            canvas.drawPath(rayPath, fillPaint)
        }
        canvas.restore()

        shade(fillPaint, whCore)
        canvas.drawCircle(0f, 0f, r, fillPaint)
        strokePaint.color = argb(0.9f, 255, 255, 255)
        strokePaint.strokeWidth = r * 0.06f
        canvas.drawCircle(0f, 0f, r * 1.1f, strokePaint)
        canvas.restore()
    }

    private fun buildHoles(h: Float) {
        bhR = h * 0.075f
        whR = h * 0.068f
        val gold = intArrayOf(245, 198, 91)
        bhHalo = RadialGradient(
            0f, 0f, bhR * 4.4f,
            intArrayOf(argb(0.26f, gold[0], gold[1], gold[2]), argb(0.26f, gold[0], gold[1], gold[2]),
                argb(0.08f, gold[0], gold[1], gold[2]), argb(0f, gold[0], gold[1], gold[2])),
            floatArrayOf(0f, 0.2045f, 0.5227f, 1f), Shader.TileMode.CLAMP
        )
        // Nothing is painted inside 1.05 radii, so the disc passes in front of the hole as a band.
        bhDisk = RadialGradient(
            0f, 0f, bhR * 3.4f,
            intArrayOf(argb(0f, 245, 198, 91), argb(0f, 245, 198, 91), argb(0.95f, 255, 244, 214),
                argb(0.75f, 245, 198, 91), argb(0.28f, 214, 140, 50), argb(0f, 214, 140, 50)),
            floatArrayOf(0f, 0.3087f, 0.3088f, 0.4332f, 0.689f, 1f), Shader.TileMode.CLAMP
        )
        bhRing = LinearGradient(
            0f, -bhR, 0f, bhR,
            argb(0.95f, 255, 244, 214), argb(0.3f, 245, 198, 91), Shader.TileMode.CLAMP
        )
        whHalo = RadialGradient(
            0f, 0f, whR * 5f,
            intArrayOf(argb(0.34f, 255, 255, 255), argb(0.34f, 255, 255, 255),
                argb(0.12f, 180, 205, 255), argb(0f, 180, 205, 255)),
            floatArrayOf(0f, 0.12f, 0.472f, 1f), Shader.TileMode.CLAMP
        )
        whRays = LinearGradient(
            whR * 0.9f, 0f, whR * 3.6f, 0f,
            argb(0.5f, 255, 255, 255), argb(0f, 255, 255, 255), Shader.TileMode.CLAMP
        )
        whCore = RadialGradient(
            0f, 0f, whR,
            intArrayOf(Color.WHITE, Color.parseColor("#EAF3FF"), argb(0.9f, 190, 215, 255)),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
        )
    }

    // ---------------------------------------------------------------------------------------
    // Helpers.
    // ---------------------------------------------------------------------------------------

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

    /** A solid colour: clears any shader left from earlier use and uses the colour's own alpha. */
    private fun solid(paint: Paint, color: Int) {
        paint.shader = null
        paint.color = color
    }

    /** A gradient at full strength; the paint's alpha can still be lowered afterwards. */
    private fun shade(paint: Paint, shader: Shader?) {
        paint.shader = shader
        paint.color = Color.WHITE
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun argb(alpha: Float, r: Int, g: Int, b: Int): Int =
        Color.argb((alpha.coerceIn(0f, 1f) * 255f).toInt(), r, g, b)

    private fun deg(radians: Float): Float = radians * RAD_TO_DEG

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
        const val CLOCK_GROUP_OFFSET_DP = 14f
        const val CLOCK_FADE_MS = 1_200L
        const val FRAME_MS = 33L
        const val IDLE_MS = 1_000L
        const val TRAIL_DOTS = 12
        const val TRAIL_STEP = 0.03f
        const val DISK_SPECKS = 150
        const val RAD_TO_DEG = 57.29578f
        val TWO_PI: Float = (2.0 * PI).toFloat()
    }
}
