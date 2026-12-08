package com.nyota.tv.protection.vpn

import com.nyota.tv.protection.ProtectionState
import com.wireguard.android.backend.BackendException

fun protectionStateFor(reason: BackendException.Reason?): ProtectionState = when (reason) {
    BackendException.Reason.VPN_NOT_AUTHORIZED -> ProtectionState.PERMISSION_REQUIRED
    BackendException.Reason.UNABLE_TO_START_VPN -> ProtectionState.VPN_CONFLICT
    else -> ProtectionState.ERROR
}
