package com.nyota.tv.protection.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nyota.tv.protection.config.SecureConfigStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val stored = SecureConfigStore(context).load() ?: return
        if (!stored.autoConnect) return
        runCatching { ProtectionService.start(context) }
    }
}
