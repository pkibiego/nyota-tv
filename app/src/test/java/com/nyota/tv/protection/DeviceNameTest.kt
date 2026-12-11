package com.nyota.tv.protection

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceNameTest {

    @Test
    fun theHardwareModelIsUsedWhenThereIsOne() {
        assertEquals("MIBOX4", DeviceName.displayName("MIBOX4"))
        assertEquals("MiTV-AESP0", DeviceName.displayName("MiTV-AESP0"))
    }

    @Test
    fun theFallbackAppliesWhenTheModelIsMissingOrBlank() {
        assertEquals(DeviceName.FALLBACK, DeviceName.displayName(null))
        assertEquals(DeviceName.FALLBACK, DeviceName.displayName("   "))
    }

    @Test
    fun surroundingWhitespaceIsTrimmed() {
        assertEquals("MIBOX4", DeviceName.displayName("  MIBOX4 "))
    }
}
