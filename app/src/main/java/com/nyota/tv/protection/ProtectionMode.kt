package com.nyota.tv.protection

enum class ProtectionMode {
    PUBLIC_ADGUARD,
    NYOTA_PRIVATE
}

object ProtectionModeResolver {
    fun initialMode(savedMode: String?, hasPrivateConfig: Boolean): ProtectionMode {
        val parsed = savedMode?.let { raw ->
            ProtectionMode.values().firstOrNull { it.name == raw }
        }
        return when {
            parsed != null -> parsed
            hasPrivateConfig -> ProtectionMode.NYOTA_PRIVATE
            else -> ProtectionMode.PUBLIC_ADGUARD
        }
    }
}

object BootDecision {
    fun shouldStart(
        mode: ProtectionMode,
        privateAutoConnect: Boolean,
        publicAutoConnect: Boolean
    ): Boolean = when (mode) {
        ProtectionMode.PUBLIC_ADGUARD -> publicAutoConnect
        ProtectionMode.NYOTA_PRIVATE -> privateAutoConnect
    }
}
