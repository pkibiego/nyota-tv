package com.nyota.tv.dream

import java.util.Random
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/**
 * Pure maths for the Nyota screensaver: no Android types, so it is unit-testable on the JVM.
 *
 * All coordinates are normalised (0..1 of the screen width/height). The view multiplies them by
 * the real size, so the same model works on 720p and 4K panels.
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

    /** How often the clock group may change position, in minutes. Text still updates each minute. */
    const val RELOCATE_EVERY_MINUTES = 3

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

    /**
     * Picks where the clock group sits next. The result is at least [MIN_JUMP] away from the
     * previous anchor (in normalised distance) and inside a safe area that keeps it off the
     * screen edges (overscan) and away from the very top and bottom.
     */
    fun nextAnchor(prevX: Float, prevY: Float, rng: Random): FloatArray {
        var best = floatArrayOf(0.5f, 0.5f)
        var bestDistance = -1f
        // A few tries; keep the farthest candidate if none clears the minimum jump.
        repeat(8) {
            val x = ANCHOR_MIN_X + rng.nextFloat() * (ANCHOR_MAX_X - ANCHOR_MIN_X)
            val y = ANCHOR_MIN_Y + rng.nextFloat() * (ANCHOR_MAX_Y - ANCHOR_MIN_Y)
            val d = distance(prevX, prevY, x, y)
            if (d > bestDistance) {
                bestDistance = d
                best = floatArrayOf(x, y)
            }
            if (d >= MIN_JUMP) return floatArrayOf(x, y)
        }
        return best
    }

    private fun distance(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = ax - bx
        val dy = ay - by
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /** Safe area is only 0.5 x 0.44 of the screen, so keep this well under its diagonal (0.67). */
    const val MIN_JUMP = 0.15f
    const val ANCHOR_MIN_X = 0.25f
    const val ANCHOR_MAX_X = 0.75f
    const val ANCHOR_MIN_Y = 0.28f
    const val ANCHOR_MAX_Y = 0.72f

    /**
     * Opacity of the clock group during a relocation/fade. [progress] runs 0..1; the group fades
     * out over the first half (old text, old place) and in over the second (new text, new place).
     */
    fun clockAlpha(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (p < 0.5f) 1f - 2f * p else 2f * p - 1f
    }

    /** True once the fade has passed its midpoint, i.e. the moment to swap text and position. */
    fun clockSwapDue(progress: Float): Boolean = progress >= 0.5f
}
