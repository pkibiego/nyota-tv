package com.nyota.tv.protection.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nyota.tv.protection.BootDecision
import com.nyota.tv.protection.ProtectionModeResolver
import com.nyota.tv.protection.config.ProtectionModeStore
import com.nyota.tv.protection.config.SecureConfigStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val store = SecureConfigStore(context)
        val modeStore = ProtectionModeStore(context)
        val stored = store.load()
        val mode = ProtectionModeResolver.initialMode(modeStore.savedMode(), stored != null)
        val shouldStart = BootDecision.shouldStart(
            mode = mode,
            privateAutoConnect = stored?.autoConnect == true,
            publicAutoConnect = modeStore.publicAutoConnect()
        )
        if (!shouldStart) return
        runCatching { ProtectionService.start(context) }
    }
}
