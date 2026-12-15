package com.nyota.tv.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingCountdownTest {

    @Test
    fun formatsMinutesAndSeconds() {
        assertEquals("Code expires in 9:42", PairingCountdown.format(9 * 60_000L + 42_000L))
        assertEquals("Code expires in 10:00", PairingCountdown.format(10 * 60_000L))
        assertEquals("Code expires in 0:01", PairingCountdown.format(1L))
        assertEquals("Code expires in 0:00", PairingCountdown.format(0L))
    }

    @Test
    fun remainingReturnsNullWhenNoExpiryIsKnown() {
        assertNull(PairingCountdown.remaining(null, 1_000L))
    }

    @Test
    fun remainingCountsDownAndReportsExpiry() {
        val expires = 600_000L
        assertEquals("Code expires in 9:00", PairingCountdown.remaining(expires, 60_000L))
        assertEquals("Code expired", PairingCountdown.remaining(expires, expires))
    }
}
