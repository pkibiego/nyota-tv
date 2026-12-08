package com.nyota.tv

import android.app.Application
import com.nyota.tv.protection.vpn.ProtectionManager

class NyotaApplication : Application() {
    lateinit var protectionManager: ProtectionManager
        private set

    override fun onCreate() {
        super.onCreate()
        protectionManager = ProtectionManager(this)
        protectionManager.registerAlwaysOnCallback()
    }
}
