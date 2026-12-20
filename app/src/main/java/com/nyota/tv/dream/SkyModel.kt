package com.nyota.tv.dream

import java.util.Random
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure maths for the Nyota screensaver: no Android types, so it is unit-testable on the JVM.
 *
 * All coordinates are normalised (0..1 of the screen width/height) unless a name says Px. The view
 * multiplies them by the real size, so the same model works on 720p and 4K panels.
 */
object SkyModel {

    /** Three parallax layers: far (slow, small, dim) to near (faster, larger). */
    const val LAYERS = 3

    /** Drift speed per layer in screen widths per second (right to left). Deliberately glacial. */
    private val LAYER_SPEED = floatArrayOf(0.0006f, 0.0012f, 0.0020f)

    /** Base star radius per layer in dp. */
    private val LAYER_RADIUS_DP = floatArrayOf(0.8f, 1.2f, 1.8f)

    private const val HERO_PERIOD_X_MS = 330_000.0
    private const val HERO_PERIOD_Y_MS = 210_000.0
    private const val HERO_PULSE_MS = 6_000.0

    class Star(
        val x: Float,
        val y: Float,
        val layer: Int,
        val radiusDp: Float,
        val phase: Float,
        val periodMs: Float,
        /** Warm stars take the brand gold tint; most are cool white. */
        val warm: Boolean
    )

    fun generateStars(count: Int, seed: Long): List<Star> {
        val rng = Random(seed)
        return List(count) {
            // Weight towards the far layer so the sky reads as deep, not busy.
            val layerRoll = rng.nextFloat()
            val layer = when {
                layerRoll < 0.55f -> 0
                layerRoll < 0.87f -> 1
                else -> 2
            }
            Star(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                layer = layer,
                radiusDp = LAYER_RADIUS_DP[layer] * (0.8f + rng.nextFloat() * 0.4f),
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                periodMs = 4_000f + rng.nextFloat() * 5_000f,
                warm = rng.nextFloat() < 0.12f
            )
        }
    }

    /** Horizontal position after [elapsedMs] of drift, wrapped to 0..1. */
    fun starX(star: Star, elapsedMs: Long): Float {
        val moved = star.x - LAYER_SPEED[star.layer] * (elapsedMs / 1000f)
        return moved - floor(moved)
    }

    /** Twinkle alpha in [MIN_ALPHA, 1]. Far layers are capped dimmer for depth. */
    fun starAlpha(star: Star, elapsedMs: Long): Float {
        val wave = 0.5f + 0.5f * sin(2f * PI.toFloat() * elapsedMs / star.periodMs + star.phase)
        val cap = LAYER_ALPHA_CAP[star.layer]
        return MIN_ALPHA + (cap - MIN_ALPHA) * wave
    }

    const val MIN_ALPHA = 0.12f
    private val LAYER_ALPHA_CAP = floatArrayOf(0.55f, 0.8f, 1f)

    /** The gold hero star wanders a slow Lissajous path, so no pixel stays lit for long. */
    fun heroX(elapsedMs: Long): Float =
        (0.5 + 0.38 * sin(2.0 * PI * elapsedMs / HERO_PERIOD_X_MS)).toFloat()

    fun heroY(elapsedMs: Long): Float =
        (0.5 + 0.34 * sin(2.0 * PI * elapsedMs / HERO_PERIOD_Y_MS + 1.3)).toFloat()

    /** Gentle breathing scale, 0.88..1.0. */
    fun heroScale(elapsedMs: Long): Float =
        (0.94 + 0.06 * sin(2.0 * PI * elapsedMs / HERO_PULSE_MS)).toFloat()

    // ---------------------------------------------------------------------------------------
    // Clock: drifts all the time on its own slow Lissajous path, like the hero star.
    // ---------------------------------------------------------------------------------------

    /** Periods differ from the hero's, so the clock and the star never travel together. */
    private const val CLOCK_PERIOD_X_MS = 410_000.0
    private const val CLOCK_PERIOD_Y_MS = 270_000.0

    /** The path stays inside the safe area: x 0.25..0.75, y 0.28..0.72 (clear of overscan). */
    const val CLOCK_CENTER_X = 0.5f
    const val CLOCK_CENTER_Y = 0.5f
    const val CLOCK_AMP_X = 0.25f
    const val CLOCK_AMP_Y = 0.22f

    /** Centre of the clock group. [phase] is a per-run random offset so each run starts elsewhere. */
    fun clockX(elapsedMs: Long, phase: Float): Float =
        (CLOCK_CENTER_X + CLOCK_AMP_X * sin(2.0 * PI * elapsedMs / CLOCK_PERIOD_X_MS + phase)).toFloat()

    fun clockY(elapsedMs: Long, phase: Float): Float =
        (CLOCK_CENTER_Y + CLOCK_AMP_Y * sin(2.0 * PI * elapsedMs / CLOCK_PERIOD_Y_MS + phase)).toFloat()

    /**
     * Opacity of the clock text during a minute change. [progress] runs 0..1; the text fades out
     * over the first half (old minute) and in over the second (new minute).
     */
    fun clockAlpha(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (p < 0.5f) 1f - 2f * p else 2f * p - 1f
    }

    /** True once the fade has passed its midpoint, i.e. the moment to swap the text. */
    fun clockSwapDue(progress: Float): Boolean = progress >= 0.5f

    // ---------------------------------------------------------------------------------------
    // Shooting stars: a small pool, a streak every few seconds, sometimes in pairs.
    // ---------------------------------------------------------------------------------------

    const val SHOOT_SLOTS = 4
    const val SHOOT_MIN_GAP_MS = 6_000L
    const val SHOOT_JITTER_MS = 8_000
    const val SHOOT_PAIR_CHANCE = 0.3f

    /** One streak. Reused by the view so the draw path allocates nothing. */
    class Shoot {
        var active = false
        var startMs = 0L
        var x = 0f
        var y = 0f
        var dx = 0f
        var dy = 0f
        var durationMs = 1_400f
    }

    fun nextShootGapMs(rng: Random): Long = SHOOT_MIN_GAP_MS + rng.nextInt(SHOOT_JITTER_MS)

    /** Starts [s] at [startMs]: mostly down-left from the upper right, sometimes down-right. */
    fun launchShoot(s: Shoot, w: Float, h: Float, startMs: Long, rng: Random) {
        val dir = if (rng.nextFloat() < 0.75f) -1f else 1f
        val angle = Math.toRadians(20.0 + rng.nextInt(20))
        val length = w * (0.18f + rng.nextFloat() * 0.12f)
        s.x = if (dir < 0f) w * (0.55f + rng.nextFloat() * 0.4f) else w * (0.05f + rng.nextFloat() * 0.4f)
        s.y = h * (0.05f + rng.nextFloat() * 0.3f)
        s.dx = (dir * cos(angle) * length).toFloat()
        s.dy = (sin(angle) * length).toFloat()
        s.durationMs = 1_100f + rng.nextFloat() * 700f
        s.startMs = startMs
        s.active = true
    }

    /** Ease-out position of the streak head along its path, 0..1, for progress [t] in 0..1. */
    fun shootHead(t: Float): Float = 1f - (1f - t) * (1f - t)

    // ---------------------------------------------------------------------------------------
    // Minute and hour events.
    // ---------------------------------------------------------------------------------------

    enum class MinuteEvent { MOON, HOLE }

    /** Every minute brings the moon; the top of the hour brings the black hole instead. */
    fun eventForMinute(minuteOfHour: Int): MinuteEvent =
        if (minuteOfHour == 0) MinuteEvent.HOLE else MinuteEvent.MOON

    // ---------------------------------------------------------------------------------------
    // Smiley moon: pops in, sticks its tongue out, wiggles, tucks it back and pops away.
    // All functions take the moon's age in ms.
    // ---------------------------------------------------------------------------------------

    const val MOON_LIFE_MS = 7_500L
    const val MOON_RADIUS_DP = 54f

    fun moonScale(ageMs: Long): Float {
        val a = ageMs.toFloat()
        return when {
            a < 650f -> easeOutBack(a / 650f)
            a < 6_900f -> 1f + 0.015f * sin(a / 260f)
            else -> max(0f, 1f - easeInBack(clamp01((a - 6_900f) / 600f)))
        }
    }

    fun moonAlpha(ageMs: Long): Float =
        if (ageMs > 7_000L) clamp01(1f - (ageMs - 7_000f) / 500f) else 1f

    /** Radians. Settles from a slight lean, then rocks gently. */
    fun moonTilt(ageMs: Long): Float {
        val a = ageMs.toFloat()
        return -0.2f * (1f - easeOutCubic(min(1f, a / 650f))) + sin(a / 900f) * 0.03f
    }

    /** Vertical bob in dp. */
    fun moonBobDp(ageMs: Long): Float = sin(ageMs / 700f) * 3f

    /** Eye openness: 1 is open. One blink near the 2.6 s mark. */
    fun moonBlink(ageMs: Long): Float {
        val a = ageMs.toFloat()
        return if (a > 2_600f && a < 2_780f) 1f - sin(PI.toFloat() * (a - 2_600f) / 180f) * 0.9f else 1f
    }

    /** Tongue length, 0 (tucked in) to about 1 (fully out), with a small overshoot on the way out. */
    fun moonTongue(ageMs: Long): Float {
        val a = ageMs.toFloat()
        return when {
            a < 900f -> 0f
            a < 1_500f -> easeOutBack((a - 900f) / 600f)
            a < 6_000f -> 1f
            a < 6_500f -> 1f - easeInCubic((a - 6_000f) / 500f)
            else -> 0f
        }
    }

    /** Radians. Tongue swing, only while the tongue is out. */
    fun moonWiggle(ageMs: Long): Float = sin(ageMs / 140f) * 0.2f * clamp01(moonTongue(ageMs))

    /**
     * Picks a random spot for the moon, in pixels, written to [out] as x, y. It prefers a spot
     * clear of the clock rectangle and the hero star; if 24 tries find none, the last one stands.
     */
    fun pickMoonSpot(
        rng: Random,
        w: Float,
        h: Float,
        radiusPx: Float,
        clockLeft: Float,
        clockTop: Float,
        clockRight: Float,
        clockBottom: Float,
        heroXPx: Float,
        heroYPx: Float,
        out: FloatArray
    ) {
        val clockGap = radiusPx * 0.45f
        val heroGap = radiusPx * 1.1f
        var x = w * 0.5f
        var y = h * 0.5f
        repeat(24) {
            x = w * (0.14f + rng.nextFloat() * 0.72f)
            y = h * (0.18f + rng.nextFloat() * 0.64f)
            val clearOfClock = x + radiusPx + clockGap < clockLeft ||
                x - radiusPx - clockGap > clockRight ||
                y + radiusPx + clockGap < clockTop ||
                y - radiusPx - clockGap > clockBottom
            val clearOfHero = hypot(x - heroXPx, y - heroYPx) > radiusPx + heroGap
            if (clearOfClock && clearOfHero) {
                out[0] = x
                out[1] = y
                return
            }
        }
        out[0] = x
        out[1] = y
    }

    // ---------------------------------------------------------------------------------------
    // Hourly black hole and white hole. Times are ms since the event began.
    //
    //   0      black hole opens (2.0 s)
    //   1.6 s  everything starts to be swallowed, nearest first (staggered over ~3 s, 2.6 s each)
    //   7.2 s  last item gone; the black hole closes (1.5 s)
    //   9.7 s  white hole opens on the far side of the screen (1.7 s)
    //   10.6 s everything is spat back out to where it belongs, nearest first
    //   16.2 s last item home; the white hole closes (1.4 s)
    //   17.6 s event over, the normal sky carries on until the next hour
    // ---------------------------------------------------------------------------------------

    const val HOLE_BH_OPEN_MS = 2_000L
    const val HOLE_SW_START_MS = 1_600L
    const val HOLE_STAGGER_MS = 2_850f
    const val HOLE_TRAVEL_MS = 2_600f
    const val HOLE_SW_END_MS = 7_200L
    const val HOLE_BH_CLOSE_MS = 1_500L
    const val HOLE_GAP_MS = 1_000L
    const val HOLE_WH_START_MS = HOLE_SW_END_MS + HOLE_BH_CLOSE_MS + HOLE_GAP_MS
    const val HOLE_WH_OPEN_MS = 1_700L
    const val HOLE_SP_START_MS = 10_600L
    const val HOLE_SP_END_MS = 16_200L
    const val HOLE_WH_CLOSE_MS = 1_400L
    const val HOLE_TOTAL_MS = HOLE_SP_END_MS + HOLE_WH_CLOSE_MS

    /** Black hole at x, y and white hole at their mirror image through the centre, in [out]. */
    fun pickHoleSpots(rng: Random, out: FloatArray) {
        val left = rng.nextBoolean()
        val bx = if (left) 0.2f + rng.nextFloat() * 0.14f else 0.66f + rng.nextFloat() * 0.14f
        val by = 0.32f + rng.nextFloat() * 0.36f
        out[0] = bx
        out[1] = by
        out[2] = 1f - bx
        out[3] = 1f - by
    }

    /** 0..1 size of the black hole. */
    fun blackHoleScale(eventMs: Long): Float = when {
        eventMs < 0L -> 0f
        eventMs < HOLE_BH_OPEN_MS -> easeOutCubic(eventMs.toFloat() / HOLE_BH_OPEN_MS)
        eventMs < HOLE_SW_END_MS -> 1f
        eventMs < HOLE_SW_END_MS + HOLE_BH_CLOSE_MS ->
            1f - easeInCubic((eventMs - HOLE_SW_END_MS).toFloat() / HOLE_BH_CLOSE_MS)
        else -> 0f
    }

    /** 0..1 size of the white hole. */
    fun whiteHoleScale(eventMs: Long): Float = when {
        eventMs < HOLE_WH_START_MS -> 0f
        eventMs < HOLE_WH_START_MS + HOLE_WH_OPEN_MS ->
            easeOutCubic((eventMs - HOLE_WH_START_MS).toFloat() / HOLE_WH_OPEN_MS)
        eventMs < HOLE_SP_END_MS -> 1f
        eventMs < HOLE_TOTAL_MS ->
            1f - easeInCubic((eventMs - HOLE_SP_END_MS).toFloat() / HOLE_WH_CLOSE_MS)
        else -> 0f
    }

    /**
     * How long an item waits before it is pulled in (or pushed out), by its distance from the hole.
     * Near items go first. [jitter01] is a random 0..1 so it is not mechanical.
     */
    fun holeDelayMs(distPx: Float, diagPx: Float, jitter01: Float): Float =
        min(1f, distPx / (0.7f * diagPx)) * HOLE_STAGGER_MS + jitter01 * 150f

    /** True while things are being spat out (the white hole is in charge). */
    fun isSpitting(eventMs: Long): Boolean = eventMs >= HOLE_SP_START_MS

    /**
     * How far an item is into the hole: 0 is at home, 1 is gone. Swallowing accelerates in;
     * spitting is fast out of the hole and settles as it reaches home.
     */
    fun holeFactor(eventMs: Long, swallowDelayMs: Float, spitDelayMs: Float): Float {
        if (eventMs < HOLE_SP_START_MS) {
            val p = clamp01((eventMs - HOLE_SW_START_MS - swallowDelayMs) / HOLE_TRAVEL_MS)
            return p * p
        }
        val p = clamp01((eventMs - HOLE_SP_START_MS - spitDelayMs) / HOLE_TRAVEL_MS)
        return 1f - easeOutCubic(p)
    }

    /** Where an item is drawn while the hole has hold of it. Reused so nothing allocates. */
    class Warp {
        var x = 0f
        var y = 0f
        var scale = 1f
        var alpha = 1f

        /** 1 at rest, up to 3.6 mid-way: stretch along the line to the hole. */
        var stretch = 1f

        /** Radians: direction from the hole to the item now, and where it started. */
        var theta = 0f
        var theta0 = 0f

        /** Radians the item has turned on its way in or out. */
        var rotation = 0f
    }

    /**
     * Spirals the item whose home is ([homeX], [homeY]) towards ([holeX], [holeY]) by [f].
     * [dir] is +1 when swallowing and -1 when spitting, so the two spirals mirror each other.
     */
    fun warp(out: Warp, homeX: Float, homeY: Float, f: Float, holeX: Float, holeY: Float, dir: Float) {
        val dx = homeX - holeX
        val dy = homeY - holeY
        val r0 = sqrt(dx * dx + dy * dy)
        val th0 = atan2(dy, dx)
        val turn = dir * SWIRL_RADIANS * f
        val r = r0 * (1f - f)
        val th = th0 + turn
        out.x = holeX + r * cos(th)
        out.y = holeY + r * sin(th)
        out.scale = max(0f, 1f - f)
        out.alpha = 1f - smoothstep(0.8f, 1f, f)
        out.stretch = 1f + 2.6f * sin(PI.toFloat() * clamp01(f))
        out.theta = th
        out.theta0 = th0
        out.rotation = turn
    }

    private const val SWIRL_RADIANS = 3.4f

    // ---------------------------------------------------------------------------------------
    // Easing.
    // ---------------------------------------------------------------------------------------

    fun clamp01(v: Float): Float = if (v < 0f) 0f else if (v > 1f) 1f else v

    fun smoothstep(a: Float, b: Float, x: Float): Float {
        val t = clamp01((x - a) / (b - a))
        return t * t * (3f - 2f * t)
    }

    fun easeOutCubic(x: Float): Float {
        val t = 1f - x
        return 1f - t * t * t
    }

    fun easeInCubic(x: Float): Float = x * x * x

    fun easeOutBack(x: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val t = x - 1f
        return 1f + c3 * t * t * t + c1 * t * t
    }

    fun easeInBack(x: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return c3 * x * x * x - c1 * x * x
    }
}
