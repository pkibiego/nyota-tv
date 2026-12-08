package com.nyota.tv

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nyota.tv.protection.vpn.ProtectionService
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtectionServiceTest {
    @Test
    fun serviceIntentTargetsProtectionService() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, ProtectionService::class.java)
            .setAction(ProtectionService.ACTION_SYNC)
        assertEquals(ProtectionService::class.java.name, intent.component?.className)
    }
}
