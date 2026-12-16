package com.nyota.tv.system

import com.nyota.tv.system.ScreensaverPolicy.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreensaverPolicyTest {

    private val pkg = "com.nyota.tv"
    private val cls = "com.nyota.tv.dream.NyotaDreamService"

    @Test
    fun appliesSilentlyWhenPermissionWasGrantedOverAdb() {
        assertEquals(Action.APPLY, ScreensaverPolicy.decide(false, false, true))
    }

    @Test
    fun promptsWhenThereIsNoPermission() {
        assertEquals(Action.PROMPT, ScreensaverPolicy.decide(false, false, false))
    }

    @Test
    fun neverActsTwice() {
        assertEquals(Action.NONE, ScreensaverPolicy.decide(true, false, true))
        assertEquals(Action.NONE, ScreensaverPolicy.decide(true, false, false))
    }

    @Test
    fun doesNothingWhenAlreadySelected() {
        assertEquals(Action.NONE, ScreensaverPolicy.decide(false, true, true))
        assertEquals(Action.NONE, ScreensaverPolicy.decide(false, true, false))
        assertEquals(Action.NONE, ScreensaverPolicy.decide(true, true, false))
    }

    @Test
    fun recognisesFullAndShortComponentForms() {
        assertTrue(ScreensaverPolicy.containsComponent("$pkg/$cls", pkg, cls))
        assertTrue(ScreensaverPolicy.containsComponent("$pkg/.dream.NyotaDreamService", pkg, cls))
    }

    @Test
    fun findsItInsideACommaSeparatedList() {
        val raw = "com.google.android.backdrop/.Backdrop, $pkg/.dream.NyotaDreamService"
        assertTrue(ScreensaverPolicy.containsComponent(raw, pkg, cls))
    }

    @Test
    fun ignoresOtherDreamsAndMalformedValues() {
        assertFalse(ScreensaverPolicy.containsComponent(null, pkg, cls))
        assertFalse(ScreensaverPolicy.containsComponent("", pkg, cls))
        assertFalse(ScreensaverPolicy.containsComponent("   ", pkg, cls))
        assertFalse(ScreensaverPolicy.containsComponent("com.other/.Dream", pkg, cls))
        assertFalse(ScreensaverPolicy.containsComponent("$pkg/", pkg, cls))
        assertFalse(ScreensaverPolicy.containsComponent("/$cls", pkg, cls))
        assertFalse(ScreensaverPolicy.containsComponent("nonsense", pkg, cls))
        // Same class name under another package must not match.
        assertFalse(ScreensaverPolicy.containsComponent("com.other/$cls", pkg, cls))
    }
}
