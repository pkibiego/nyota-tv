package com.nyota.tv.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDestinationsTest {

    @Test
    fun frameworkSettingsStubIsRejected() {
        assertFalse(
            SettingsDestinations.isUsableSystemDestination(
                "com.google.android.tv.frameworkpackagestubs",
                "com.google.android.tv.frameworkpackagestubs.Stubs\$SettingsStub"
            )
        )
    }

    @Test
    fun chooserResolverActivityIsRejected() {
        assertFalse(
            SettingsDestinations.isUsableSystemDestination(
                "android",
                "com.android.internal.app.ResolverActivity"
            )
        )
    }

    @Test
    fun realTvSettingsActivitiesAreUsable() {
        assertTrue(
            SettingsDestinations.isUsableSystemDestination(
                "com.android.tv.settings",
                "com.android.tv.settings.MainSettings"
            )
        )
        assertTrue(
            SettingsDestinations.isUsableSystemDestination(
                "com.android.tv.settings",
                "com.android.tv.settings.system.development.DevelopmentActivity"
            )
        )
    }
}
