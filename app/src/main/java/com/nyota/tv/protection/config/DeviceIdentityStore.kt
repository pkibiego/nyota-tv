package com.nyota.tv.protection.config

import com.wireguard.crypto.KeyPair

class DeviceIdentityStore {
    private var cached: KeyPair? = null

    fun keyPair(): KeyPair = cached ?: KeyPair().also { cached = it }

    fun clear() {
        cached = null
    }
}
