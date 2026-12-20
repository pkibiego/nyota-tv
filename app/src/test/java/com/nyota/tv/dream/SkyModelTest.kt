package com.nyota.tv.dream

import java.util.Random
import kotlin.math.hypot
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

    // --- Clock drift ------------------------------------------------------------------------

    private val phases = floatArrayOf(0f, 1.3f, 2.9f, 4.0f, 5.9f)

    @Test
    fun clockStaysInsideTheSafeArea() {
        phases.forEach { phase ->
            for (t in 0L..3_000_000L step 9_000L) {
                val x = SkyModel.clockX(t, phase)
                val y = SkyModel.clockY(t, phase)
                assertTrue("x=$x", x in 0.25f - 1e-4f..0.75f + 1e-4f)
                assertTrue("y=$y", y in 0.28f - 1e-4f..0.72f + 1e-4f)
            }
        }
    }

    @Test
    fun clockNeverSitsStill() {
        // Burn-in guard: within any 30 s the clock group strays at least 0.002 of the screen (about
        // 4 px on a 1080p panel) from where it started, so no digit stroke stays on the same pixels.
        phases.forEach { phase ->
            for (t in 0L..2_000_000L step 13_000L) {
                val x0 = SkyModel.clockX(t, phase)
                val y0 = SkyModel.clockY(t, phase)
                val farthest = (1..30).maxOf {
                    hypot(SkyModel.clockX(t + it * 1_000L, phase) - x0, SkyModel.clockY(t + it * 1_000L, phase) - y0)
                }
                assertTrue("strayed only $farthest at $t", farthest >= 0.002f)
            }
        }
    }

    @Test
    fun clockTakesAWanderingPathNotAStraightLine() {
        val xs = (0L..800_000L step 20_000L).map { SkyModel.clockX(it, 0.6f) }
        assertTrue(xs.max() - xs.min() > 0.4f)
        val ys = (0L..800_000L step 20_000L).map { SkyModel.clockY(it, 2.1f) }
        assertTrue(ys.max() - ys.min() > 0.3f)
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

    // --- Shooting stars ---------------------------------------------------------------------

    @Test
    fun shootingStarsComeEverySixToFourteenSeconds() {
        val rng = Random(3L)
        repeat(500) {
            val gap = SkyModel.nextShootGapMs(rng)
            assertTrue("gap=$gap", gap in 6_000L..14_000L)
        }
    }

    @Test
    fun shootingStarsStartOnScreenAndFallDownwards() {
        val rng = Random(21L)
        val s = SkyModel.Shoot()
        var left = 0
        var right = 0
        repeat(1_000) {
            SkyModel.launchShoot(s, 1920f, 1080f, 5_000L, rng)
            assertTrue(s.active)
            assertEquals(5_000L, s.startMs)
            assertTrue("x=${s.x}", s.x in 0f..1920f)
            assertTrue("y=${s.y}", s.y in 0f..(1080f * 0.35f + 1f))
            assertTrue(s.dy > 0f)
            assertTrue(s.durationMs in 1_100f..1_800f)
            // The streak stays within the screen horizontally for most of its run.
            assertTrue(hypot(s.dx, s.dy) in (1920f * 0.18f - 1f)..(1920f * 0.30f + 1f))
            if (s.dx < 0f) left++ else right++
        }
        // Mostly down-left, sometimes down-right.
        assertTrue("left=$left right=$right", left > right && right > 100)
    }

    @Test
    fun shootingStarHeadEasesOut() {
        assertEquals(0f, SkyModel.shootHead(0f), 1e-6f)
        assertEquals(1f, SkyModel.shootHead(1f), 1e-6f)
        var last = 0f
        for (i in 1..20) {
            val v = SkyModel.shootHead(i / 20f)
            assertTrue(v > last)
            last = v
        }
        // Fast at the start: more than half of the run is covered in the first quarter of the time.
        assertTrue(SkyModel.shootHead(0.3f) > 0.5f)
    }

    // --- Minute and hour events -------------------------------------------------------------

    @Test
    fun theMoonComesEveryMinuteAndTheHoleOnTheHour() {
        assertEquals(SkyModel.MinuteEvent.HOLE, SkyModel.eventForMinute(0))
        for (m in 1..59) assertEquals(SkyModel.MinuteEvent.MOON, SkyModel.eventForMinute(m))
    }

    // --- Smiley moon ------------------------------------------------------------------------

    @Test
    fun moonPopsInWithAnOvershootSettlesAndPopsAway() {
        assertEquals(0f, SkyModel.moonScale(0L), 1e-4f)
        val peak = (0L..650L step 10L).maxOf { SkyModel.moonScale(it) }
        assertTrue("peak=$peak", peak > 1.05f)
        assertEquals(1f, SkyModel.moonScale(3_000L), 0.02f)
        assertEquals(0f, SkyModel.moonScale(SkyModel.MOON_LIFE_MS), 1e-3f)
        assertEquals(1f, SkyModel.moonAlpha(3_000L), 1e-6f)
        assertEquals(0f, SkyModel.moonAlpha(SkyModel.MOON_LIFE_MS), 1e-6f)
        for (t in 0L..SkyModel.MOON_LIFE_MS step 50L) {
            assertTrue(SkyModel.moonScale(t) >= 0f)
            assertTrue(SkyModel.moonAlpha(t) in 0f..1f)
        }
    }

    @Test
    fun moonSticksItsTongueOutWiggleAndTucksItBack() {
        assertEquals(0f, SkyModel.moonTongue(0L), 0f)
        assertEquals(0f, SkyModel.moonTongue(899L), 0f)
        assertEquals(1f, SkyModel.moonTongue(3_000L), 1e-6f)
        assertEquals(0f, SkyModel.moonTongue(6_500L), 1e-6f)
        assertEquals(0f, SkyModel.moonTongue(SkyModel.MOON_LIFE_MS), 0f)
        // Wiggles while out, still while tucked in.
        assertEquals(0f, SkyModel.moonWiggle(500L), 0f)
        val wiggle = (2_000L..4_000L step 20L).map { SkyModel.moonWiggle(it) }
        assertTrue(wiggle.max() > 0.1f && wiggle.min() < -0.1f)
        assertTrue(wiggle.all { it in -0.21f..0.21f })
    }

    @Test
    fun moonBlinksOnceAndOtherwiseKeepsItsEyesOpen() {
        assertEquals(1f, SkyModel.moonBlink(0L), 0f)
        assertEquals(1f, SkyModel.moonBlink(2_500L), 0f)
        assertEquals(0.1f, SkyModel.moonBlink(2_690L), 0.02f)
        assertEquals(1f, SkyModel.moonBlink(3_000L), 0f)
        // Only one blink: every closed-eye moment falls inside the one short window.
        val closed = (0L..SkyModel.MOON_LIFE_MS step 10L).filter { SkyModel.moonBlink(it) < 0.5f }
        assertTrue(closed.isNotEmpty())
        assertTrue(closed.all { it in 2_600L..2_780L })
    }

    @Test
    fun moonLandsInsideTheScreenAndClearOfTheClockAndHero() {
        val rng = Random(8L)
        val out = FloatArray(2)
        val w = 1920f
        val h = 1080f
        val r = 108f
        // Clock box in the middle, hero star to the lower left.
        repeat(500) {
            SkyModel.pickMoonSpot(rng, w, h, r, 800f, 480f, 1100f, 620f, 500f, 700f, out)
            val x = out[0]
            val y = out[1]
            assertTrue("x=$x", x in (w * 0.14f)..(w * 0.86f))
            assertTrue("y=$y", y in (h * 0.18f)..(h * 0.82f))
            val overlapsClock = x + r > 800f && x - r < 1100f && y + r > 480f && y - r < 620f
            assertFalse("moon at $x,$y covers the clock", overlapsClock)
            assertTrue("moon at $x,$y covers the hero", hypot(x - 500f, y - 700f) > r)
        }
    }

    // --- Black hole and white hole ----------------------------------------------------------

    @Test
    fun holeSpotsAreOnOppositeSidesOfTheScreen() {
        val rng = Random(13L)
        val out = FloatArray(4)
        repeat(500) {
            SkyModel.pickHoleSpots(rng, out)
            val bx = out[0]
            val by = out[1]
            assertTrue("bx=$bx", bx in 0.2f..0.34f || bx in 0.66f..0.8f)
            assertTrue("by=$by", by in 0.32f..0.68f)
            assertEquals(1f - bx, out[2], 1e-6f)
            assertEquals(1f - by, out[3], 1e-6f)
            assertTrue(kotlin.math.abs(out[0] - out[2]) >= 0.3f)
        }
    }

    @Test
    fun holeTimelineLeavesRoomForEveryItemToFinish() {
        val latestDelay = SkyModel.HOLE_STAGGER_MS + 150f
        assertTrue(SkyModel.HOLE_SW_START_MS + latestDelay + SkyModel.HOLE_TRAVEL_MS <= SkyModel.HOLE_SW_END_MS)
        assertTrue(SkyModel.HOLE_SP_START_MS + latestDelay + SkyModel.HOLE_TRAVEL_MS <= SkyModel.HOLE_SP_END_MS)
        // The black hole is gone before the white hole opens, and the white hole opens before spitting.
        assertTrue(SkyModel.HOLE_SW_END_MS + SkyModel.HOLE_BH_CLOSE_MS < SkyModel.HOLE_WH_START_MS)
        assertTrue(SkyModel.HOLE_WH_START_MS <= SkyModel.HOLE_SP_START_MS)
        assertEquals(17_600L, SkyModel.HOLE_TOTAL_MS)
    }

    @Test
    fun blackHoleOpensStaysAndCloses() {
        assertEquals(0f, SkyModel.blackHoleScale(-1L), 0f)
        assertEquals(0f, SkyModel.blackHoleScale(0L), 1e-6f)
        var last = 0f
        for (t in 0L..SkyModel.HOLE_BH_OPEN_MS step 100L) {
            val s = SkyModel.blackHoleScale(t)
            assertTrue(s >= last - 1e-6f)
            last = s
        }
        assertEquals(1f, SkyModel.blackHoleScale(4_000L), 0f)
        assertEquals(0f, SkyModel.blackHoleScale(SkyModel.HOLE_SW_END_MS + SkyModel.HOLE_BH_CLOSE_MS), 1e-6f)
        assertEquals(0f, SkyModel.blackHoleScale(SkyModel.HOLE_TOTAL_MS), 0f)
    }

    @Test
    fun whiteHoleOpensAfterTheBlackOneIsGoneAndCloses() {
        assertEquals(0f, SkyModel.whiteHoleScale(0L), 0f)
        assertEquals(0f, SkyModel.whiteHoleScale(SkyModel.HOLE_WH_START_MS - 1L), 0f)
        assertEquals(1f, SkyModel.whiteHoleScale(13_000L), 0f)
        assertEquals(0f, SkyModel.whiteHoleScale(SkyModel.HOLE_TOTAL_MS), 1e-6f)
        // Never both at full size.
        for (t in 0L..SkyModel.HOLE_TOTAL_MS step 50L) {
            assertTrue(SkyModel.blackHoleScale(t) < 0.01f || SkyModel.whiteHoleScale(t) < 0.01f)
        }
    }

    @Test
    fun nearItemsAreTakenBeforeFarOnes() {
        val diag = 2203f
        val near = SkyModel.holeDelayMs(100f, diag, 0f)
        val far = SkyModel.holeDelayMs(1_800f, diag, 0f)
        assertTrue(near < far)
        assertTrue(far <= SkyModel.HOLE_STAGGER_MS + 1e-3f)
        assertTrue(SkyModel.holeDelayMs(5_000f, diag, 0.999f) <= SkyModel.HOLE_STAGGER_MS + 150f)
        assertTrue(SkyModel.holeDelayMs(0f, diag, 0f) >= 0f)
    }

    @Test
    fun everythingIsSwallowedThenSpatBackHome() {
        val delays = floatArrayOf(0f, 500f, 1_500f, 2_999f)
        delays.forEach { d ->
            // Home until its turn, then in, accelerating.
            assertEquals(0f, SkyModel.holeFactor(SkyModel.HOLE_SW_START_MS + d.toLong() - 1L, d, 0f), 0f)
            var last = 0f
            for (t in 0L..SkyModel.HOLE_SW_END_MS step 50L) {
                val f = SkyModel.holeFactor(t, d, 0f)
                assertTrue(f >= last - 1e-6f)
                last = f
            }
            // Gone by the time the black hole closes, and stays gone through the dark gap.
            assertEquals(1f, SkyModel.holeFactor(SkyModel.HOLE_SW_END_MS, d, 0f), 1e-6f)
            assertEquals(1f, SkyModel.holeFactor(SkyModel.HOLE_SP_START_MS - 1L, d, 0f), 1e-6f)
            // Spat out starting at the hole, decelerating, home by the end.
            assertEquals(1f, SkyModel.holeFactor(SkyModel.HOLE_SP_START_MS + d.toLong(), 0f, d), 1e-3f)
            last = 1f
            for (t in SkyModel.HOLE_SP_START_MS..SkyModel.HOLE_SP_END_MS step 50L) {
                val f = SkyModel.holeFactor(t, 0f, d)
                assertTrue(f <= last + 1e-6f)
                last = f
            }
            assertEquals(0f, SkyModel.holeFactor(SkyModel.HOLE_SP_END_MS, 0f, d), 1e-6f)
            assertEquals(0f, SkyModel.holeFactor(SkyModel.HOLE_TOTAL_MS, 0f, d), 1e-6f)
        }
    }

    @Test
    fun swallowedItemsSpiralIntoTheHoleAndShrinkAway() {
        val w = SkyModel.Warp()
        // At home nothing changes.
        SkyModel.warp(w, 100f, 40f, 0f, 0f, 0f, 1f)
        assertEquals(100f, w.x, 1e-3f)
        assertEquals(40f, w.y, 1e-3f)
        assertEquals(1f, w.scale, 1e-6f)
        assertEquals(1f, w.alpha, 1e-6f)
        assertEquals(1f, w.stretch, 1e-6f)
        assertEquals(0f, w.rotation, 1e-6f)
        // Part-way it is closer to the hole, smaller and stretched.
        SkyModel.warp(w, 100f, 0f, 0.5f, 0f, 0f, 1f)
        assertEquals(50f, hypot(w.x, w.y), 1e-2f)
        assertEquals(0.5f, w.scale, 1e-6f)
        assertTrue(w.stretch > 3f)
        // Fully in it sits at the hole, invisible.
        SkyModel.warp(w, 100f, 0f, 1f, 10f, 20f, 1f)
        assertEquals(10f, w.x, 1e-3f)
        assertEquals(20f, w.y, 1e-3f)
        assertEquals(0f, w.scale, 1e-6f)
        assertEquals(0f, w.alpha, 1e-6f)
        // Distance to the hole only ever shrinks as the item goes in.
        var lastDist = Float.MAX_VALUE
        for (i in 0..20) {
            SkyModel.warp(w, 300f, 200f, i / 20f, 50f, 60f, 1f)
            val d = hypot(w.x - 50f, w.y - 60f)
            assertTrue(d <= lastDist + 1e-3f)
            lastDist = d
        }
    }

    @Test
    fun spitSpiralMirrorsTheSwallowSpiral() {
        val a = SkyModel.Warp()
        val b = SkyModel.Warp()
        SkyModel.warp(a, 200f, 100f, 0.6f, 0f, 0f, 1f)
        SkyModel.warp(b, 200f, 100f, 0.6f, 0f, 0f, -1f)
        assertEquals(a.rotation, -b.rotation, 1e-6f)
        assertEquals(hypot(a.x, a.y), hypot(b.x, b.y), 1e-3f)
        assertTrue(a.rotation > 0f && b.rotation < 0f)
    }

    @Test
    fun spittingIsTheSecondHalf() {
        assertFalse(SkyModel.isSpitting(0L))
        assertFalse(SkyModel.isSpitting(SkyModel.HOLE_SP_START_MS - 1L))
        assertTrue(SkyModel.isSpitting(SkyModel.HOLE_SP_START_MS))
        assertTrue(SkyModel.isSpitting(SkyModel.HOLE_TOTAL_MS))
    }

    // --- Easing -----------------------------------------------------------------------------

    @Test
    fun easingsHitTheirEndpoints() {
        listOf(
            SkyModel::easeOutCubic, SkyModel::easeInCubic, SkyModel::easeOutBack, SkyModel::easeInBack
        ).forEach { ease ->
            assertEquals(0f, ease(0f), 1e-5f)
            assertEquals(1f, ease(1f), 1e-5f)
        }
        assertEquals(0f, SkyModel.smoothstep(0.8f, 1f, 0.5f), 0f)
        assertEquals(1f, SkyModel.smoothstep(0.8f, 1f, 1.2f), 0f)
        assertEquals(0.5f, SkyModel.smoothstep(0.8f, 1f, 0.9f), 1e-6f)
    }
}
