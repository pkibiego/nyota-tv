package com.nyota.tv.protection

import com.nyota.tv.protection.config.SecretCipher
import com.nyota.tv.protection.config.SecretStore
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.StoredProtection
import com.nyota.tv.protection.model.TunnelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureConfigStoreTest {

    private val backing = InMemorySecretStore()
    private val store = SecureConfigStore(backing, InMemoryCipher())

    private val config = TunnelConfig(
        "MDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDA=",
        "nyota.tands.co.ke:51821",
        "10.67.0.2/32",
        "10.67.0.1",
        "10.67.0.1/32",
        25,
        1,
        "aggressive"
    )

    @Test
    fun roundTripAndClear() {
        store.clear()
        assertNull(store.load())
        store.save(StoredProtection("api-token", "private-key", config, true))
        val loaded = store.load()!!
        assertEquals("api-token", loaded.apiToken)
        assertEquals(config, loaded.config)
        assertTrue(loaded.autoConnect)
        assertFalse(backing.read("blob").isNullOrBlank())
        store.clear()
        assertNull(store.load())
    }
}

class InMemoryCipher : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray()
    override fun decrypt(cipher: ByteArray): ByteArray = cipher.reversedArray()
}

class InMemorySecretStore : SecretStore {
    private val values = mutableMapOf<String, String>()
    override fun read(key: String): String? = values[key]
    override fun write(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}
