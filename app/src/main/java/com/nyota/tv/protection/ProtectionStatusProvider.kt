package com.nyota.tv.protection

interface ProtectionStatusProvider {
    fun snapshot(): ProtectionSnapshot
}

class NotConfiguredProtectionStatus : ProtectionStatusProvider {
    override fun snapshot(): ProtectionSnapshot = ProtectionSnapshot()
}
