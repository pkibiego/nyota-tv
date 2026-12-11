package com.nyota.tv.protection

import java.security.KeyStoreException
import java.util.Base64
import javax.crypto.AEADBadTagException
import com.nyota.tv.protection.config.SecretCipher
import com.nyota.tv.protection.config.SecretStore
import com.nyota.tv.protection.config.SecureConfigStore
import com.nyota.tv.protection.model.PendingPairing
import com.nyota.tv.protection.model.StoredProtection
import com.nyota.tv.protection.model.TunnelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    @Test
    fun definiteCorruptionClearsTheStoredIdentity() {
        store.save(StoredProtection("api-token", "private-key", config, true))
        // Not even base64.
        backing.write("blob", "%%% not base64 %%%")
        assertNull(store.load())
        assertNull("a corrupt blob is dropped", backing.read("blob"))
        assertNull(store.lastLoadError)
    }

    @Test
    fun aTagMismatchClearsTheStoredIdentity() {
        val failing = SecureConfigStore(backing, FailingCipher { AEADBadTagException("bad tag") })
        backing.write("blob", Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)))
        assertNull(failing.load())
        assertNull(backing.read("blob"))
        assertNull(failing.lastLoadError)
    }

    @Test
    fun aSchemaErrorClearsTheStoredIdentity() {
        store.save(StoredProtection("api-token", "private-key", config, true))
        // Decrypts fine, but the JSON has none of the required fields.
        backing.write("blob", Base64.getEncoder().encodeToString("{}".toByteArray().reversedArray()))
        assertNull(store.load())
        assertNull(backing.read("blob"))
    }

    @Test
    fun aTransientKeystoreFailureKeepsTheBlobAndReportsTheError() {
        store.save(StoredProtection("api-token", "private-key", config, true))
        val original = backing.read("blob")
        val failing = SecureConfigStore(backing, FailingCipher { KeyStoreException("keystore busy") })

        assertNull(failing.load())
        assertEquals("the paired identity must survive", original, backing.read("blob"))
        assertNotNull("the failure must be surfaced", failing.lastLoadError)

        // The same blob still loads once the keystore recovers.
        assertEquals("api-token", store.load()?.apiToken)
    }

    @Test
    fun pendingPairingFollowsTheSameRule() {
        store.savePending(PendingPairing("ABCD-EFGH", "poll", "private", "Nyota TV", 42L))
        val original = backing.read("pending")

        val failing = SecureConfigStore(backing, FailingCipher { KeyStoreException("keystore busy") })
        assertNull(failing.loadPending())
        assertEquals(original, backing.read("pending"))
        assertNotNull(failing.lastLoadError)

        backing.write("pending", "%%% not base64 %%%")
        assertNull(store.loadPending())
        assertNull(backing.read("pending"))
    }
}

class InMemoryCipher : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray()
    override fun decrypt(cipher: ByteArray): ByteArray = cipher.reversedArray()
}

class FailingCipher(private val failure: () -> Throwable) : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = plain
    override fun decrypt(cipher: ByteArray): ByteArray = throw failure()
}

class InMemorySecretStore : SecretStore {
    private val values = mutableMapOf<String, String>()
    override fun read(key: String): String? = values[key]
    override fun write(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}
