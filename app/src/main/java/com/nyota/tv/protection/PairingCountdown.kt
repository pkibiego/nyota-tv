package com.nyota.tv.protection

object PairingCountdown {
    fun format(remainingMillis: Long): String {
        val totalSeconds = ((remainingMillis.coerceAtLeast(0L) + 999L) / 1000L).toInt()
        return "Code expires in %d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }

    fun remaining(expiresAtMillis: Long?, now: Long): String? = when {
        expiresAtMillis == null -> null
        expiresAtMillis <= now -> "Code expired"
        else -> format(expiresAtMillis - now)
    }
}
