package com.nyota.tv.protection.diagnostics

/**
 * Maps Android's Private DNS setting onto a warning, because either mode lets some lookups
 * skip Nyota's resolver and quietly defeats DNS filtering.
 *
 * Pure so it can be unit tested; the caller supplies the values from
 * `Settings.Global.PRIVATE_DNS_MODE` / `PRIVATE_DNS_SPECIFIER`.
 */
object PrivateDns {

    const val MODE_OFF = "off"
    const val MODE_OPPORTUNISTIC = "opportunistic"
    const val MODE_HOSTNAME = "hostname"

    fun warning(mode: String?, specifier: String? = null): String? =
        when (mode?.trim()?.lowercase()) {
            MODE_HOSTNAME -> {
                val name = specifier?.trim().orEmpty()
                if (name.isEmpty()) {
                    "Private DNS is set to a hostname, so some lookups may skip filtering."
                } else {
                    "Private DNS is set to $name, so some lookups may skip filtering."
                }
            }
            MODE_OPPORTUNISTIC ->
                "Private DNS is set to Automatic, which can let some lookups skip filtering."
            else -> null
        }

    /** Short form for the status chip; null when nothing needs saying. */
    fun chipSuffix(mode: String?): String? = if (warning(mode) == null) null else " · Private DNS"
}
