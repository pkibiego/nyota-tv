package com.nyota.tv.protection

/**
 * The name a TV is enrolled under, before an admin renames it to a room.
 *
 * Hardcoding one string made every device row on the server read "Nyota TV"; the hardware
 * model at least says which box it is (`MIBOX4`, `MiTV-AESP0`).
 */
object DeviceName {

    const val FALLBACK = "Nyota TV"

    fun displayName(model: String?): String =
        model?.trim()?.takeIf { it.isNotEmpty() } ?: FALLBACK
}
