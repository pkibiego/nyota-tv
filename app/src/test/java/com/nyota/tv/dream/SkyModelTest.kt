package com.nyota.tv.dream

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyModelTest {

    @Test
    fun sameSeedGivesSameSky() {
        val a = SkyModel.generateStars(50, 42L)
        val b = SkyModel.generateStars(50, 42L)
        assertEquals(a.size, b.size)
        a.indices.forEach {
            assertEquals(a[it].x, b[it].x, 0f)
            assertEquals(a[it].y, b[it].y, 0f)
            assertEquals(a[it].layer, b[it].layer)
        }
    }

    @Test
    fun starsStartInsideTheScreenAndOnValidLayers() {
        val stars = SkyModel.generateStars(500, 7L)
        assertEquals(500, stars.size)
        stars.forEach {
            assertTrue(it.x in 0f..1f)
            assertTrue(it.y in 0f..1f)
            assertTrue(it.layer in 0 until SkyModel.LAYERS)
            assertTrue(it.radiusDp > 0f)
            assertTrue(it.periodMs >= 4_000f)
        }
    }

    @Test
    fun farLayerHasMostStars() {
        val stars = SkyModel.generateStars(2_000, 1L)
        val far = stars.count { it.layer == 0 }
        val near = stars.count { it.layer == 2 }
        assertTrue(far > near)
    }

    @Test
    fun driftStaysWrappedAndMovesLeft() {
        val star = SkyModel.generateStars(1, 3L)[0]
        val hours = listOf(0L, 1_000L, 60_000L, 3_600_000L, 86_400_000L)
        hours.forEach { t ->
            val x = SkyModel.starX(star, t)
            assertTrue("x=$x at $t", x >= 0f && x < 1f)
        }
        // A short step moves the star to the left (smaller x) unless it wraps.
        val a = SkyModel.starX(star, 0L)
        val b = SkyModel.starX(star, 10_000L)
        assertTrue(b < a || b > 0.9f)
    }

    @Test
    fun twinkleAlphaStaysInRange() {
        val stars = SkyModel.generateStars(200, 9L)
        stars.forEach { star ->
            for (t in 0L..20_000L step 500L) {
                val a = SkyModel.starAlpha(star, t)
                assertTrue(a >= SkyModel.MIN_ALPHA - 1e-4f && a <= 1f + 1e-4f)
            }
        }
    }

    @Test
    fun heroStaysWellInsideTheScreen() {
        for (t in 0L..1_000_000L step 7_000L) {
            val x = SkyModel.heroX(t)
            val y = SkyModel.heroY(t)
            assertTrue("x=$x", x in 0.1f..0.9f)
            assertTrue("y=$y", y in 0.1f..0.9f)
            assertTrue(SkyModel.heroScale(t) in 0.87f..1.01f)
        }
    }

    @Test
    fun heroPositionChangesOverTime() {
        // Burn-in guard: the hero must not sit on the same pixel for minutes.
        val moved = SkyModel.heroX(60_000L) != SkyModel.heroX(0L) ||
            SkyModel.heroY(60_000L) != SkyModel.heroY(0L)
        assertTrue(moved)
    }

    @Test
    fun anchorsStayInsideTheSafeArea() {
        val rng = Random(5L)
        var x = 0.5f
        var y = 0.5f
        repeat(500) {
            val next = SkyModel.nextAnchor(x, y, rng)
            assertTrue(next[0] in SkyModel.ANCHOR_MIN_X..SkyModel.ANCHOR_MAX_X)
            assertTrue(next[1] in SkyModel.ANCHOR_MIN_Y..SkyModel.ANCHOR_MAX_Y)
            x = next[0]
            y = next[1]
        }
    }

    @Test
    fun anchorsJumpFarEnoughToMatter() {
        val rng = Random(11L)
        var x = 0.5f
        var y = 0.5f
        var farEnough = 0
        repeat(200) {
            val next = SkyModel.nextAnchor(x, y, rng)
            val dx = next[0] - x
            val dy = next[1] - y
            if (kotlin.math.sqrt(dx * dx + dy * dy) >= SkyModel.MIN_JUMP) farEnough++
            x = next[0]
            y = next[1]
        }
        // Eight tries per move make a short hop very rare (about 1 in 10,000 from the centre).
        assertTrue("only $farEnough of 200 jumped far enough", farEnough >= 195)
    }

    @Test
    fun clockFadesOutThenIn() {
        assertEquals(1f, SkyModel.clockAlpha(0f), 1e-6f)
        assertEquals(0f, SkyModel.clockAlpha(0.5f), 1e-6f)
        assertEquals(1f, SkyModel.clockAlpha(1f), 1e-6f)
        assertTrue(SkyModel.clockAlpha(0.25f) in 0.4f..0.6f)
        assertTrue(SkyModel.clockAlpha(0.75f) in 0.4f..0.6f)
        // Out-of-range progress is clamped, never negative or above 1.
        assertEquals(1f, SkyModel.clockAlpha(-3f), 1e-6f)
        assertEquals(1f, SkyModel.clockAlpha(9f), 1e-6f)
    }

    @Test
    fun clockSwapsOnlyAfterTheMidpoint() {
        assertFalse(SkyModel.clockSwapDue(0f))
        assertFalse(SkyModel.clockSwapDue(0.49f))
        assertTrue(SkyModel.clockSwapDue(0.5f))
        assertTrue(SkyModel.clockSwapDue(1f))
    }
}
