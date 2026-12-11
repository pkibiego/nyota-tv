package com.nyota.tv.protection.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrivateDnsTest {

    @Test
    fun hostnameModeNamesTheResolverItBypassesTo() {
        val warning = PrivateDns.warning(PrivateDns.MODE_HOSTNAME, "dns.google")
        assertEquals(
            "Private DNS is set to dns.google, so lookups bypass Nyota's resolver.",
            warning
        )
        assertEquals(
            " · Private DNS",
            PrivateDns.chipSuffix(PrivateDns.MODE_HOSTNAME)
        )
    }

    @Test
    fun hostnameModeWithoutASpecifierStillWarns() {
        assertEquals(
            "Private DNS is set to a hostname, so lookups bypass Nyota's resolver.",
            PrivateDns.warning(PrivateDns.MODE_HOSTNAME, null)
        )
    }

    @Test
    fun opportunisticModeWarnsAboutAutomatic() {
        assertEquals(
            "Private DNS is set to Automatic, which can bypass Nyota's resolver.",
            PrivateDns.warning(PrivateDns.MODE_OPPORTUNISTIC)
        )
    }

    @Test
    fun offOrUnknownModesAreSilent() {
        assertNull(PrivateDns.warning(PrivateDns.MODE_OFF))
        assertNull(PrivateDns.warning(null))
        assertNull(PrivateDns.warning(""))
        assertNull(PrivateDns.chipSuffix(PrivateDns.MODE_OFF))
    }

    @Test
    fun modeIsCaseAndWhitespaceInsensitive() {
        assertEquals(
            "Private DNS is set to Automatic, which can bypass Nyota's resolver.",
            PrivateDns.warning(" Opportunistic ")
        )
    }
}
