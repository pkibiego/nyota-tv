package com.nyota.tv.protection.config

import android.content.Context
import java.security.UnrecoverableKeyException
import java.util.Base64
import javax.crypto.AEADBadTagException
import com.nyota.tv.protection.model.PendingPairing
import com.nyota.tv.protection.model.StoredProtection
import com.nyota.tv.protection.model.TunnelConfig
import org.json.JSONException
import org.json.JSONObject

interface SecretStore {
    fun read(key: String): String?
    fun write(key: String, value: String?)
}

class SharedPreferencesSecretStore(context: Context) : SecretStore {
    private val prefs = context.getSharedPreferences("nyota_protection", Context.MODE_PRIVATE)

    override fun read(key: String): String? = prefs.getString(key, null)

    override fun write(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }
}

class SecureConfigStore(
    private val store: SecretStore,
    private val cipher: SecretCipher = AndroidKeystoreCipher()
) {
    constructor(context: Context) : this(SharedPreferencesSecretStore(context))

    /**
     * Last read failure that was **not** treated as corruption. The encrypted blob is kept in
     * that case, so a transient Keystore/provider error never silently unpairs the TV.
     */
    @Volatile
    var lastLoadError: Throwable? = null
        private set

    fun save(value: StoredProtection) {
        val json = JSONObject()
            .put("api_token", value.apiToken)
            .put("private_key", value.privateKey)
            .put("auto_connect", value.autoConnect)
            .put(
                "config",
                JSONObject()
                    .put("server_public_key", value.config.serverPublicKey)
                    .put("endpoint", value.config.endpoint)
                    .put("address", value.config.address)
                    .put("dns", value.config.dns)
                    .put("allowed_ips", value.config.allowedIps)
                    .put("persistent_keepalive", value.config.persistentKeepalive)
                    .put("config_version", value.config.configVersion)
                    .put("policy", value.config.policy)
            )
        val encrypted = cipher.encrypt(json.toString().toByteArray(Charsets.UTF_8))
        store.write("blob", Base64.getEncoder().encodeToString(encrypted))
    }

    fun load(): StoredProtection? {
        val blob = store.read("blob") ?: return null
        return try {
            decodeProtection(blob)
        } catch (error: Throwable) {
            if (ConfigLoadFailure.isCorruption(error)) {
                lastLoadError = null
                clear()
            } else {
                // Keep the blob: the identity is still valid, the read just failed.
                lastLoadError = error
            }
            null
        }
    }

    private fun decodeProtection(blob: String): StoredProtection {
        val json = JSONObject(String(cipher.decrypt(Base64.getDecoder().decode(blob))))
        val config = json.getJSONObject("config")
        return StoredProtection(
            apiToken = json.getString("api_token"),
            privateKey = json.getString("private_key"),
            config = TunnelConfig(
                serverPublicKey = config.getString("server_public_key"),
                endpoint = config.getString("endpoint"),
                address = config.getString("address"),
                dns = config.getString("dns"),
                allowedIps = config.getString("allowed_ips"),
                persistentKeepalive = config.getInt("persistent_keepalive"),
                configVersion = config.getInt("config_version"),
                policy = config.getString("policy")
            ),
            autoConnect = json.getBoolean("auto_connect")
        )
    }

    fun savePending(value: PendingPairing) {
        val json = JSONObject()
            .put("code", value.code)
            .put("poll_token", value.pollToken)
            .put("private_key", value.privateKey)
            .put("display_name", value.displayName)
            .put("expires_at", value.expiresAtMillis)
        val encrypted = cipher.encrypt(json.toString().toByteArray(Charsets.UTF_8))
        store.write("pending", Base64.getEncoder().encodeToString(encrypted))
    }

    fun loadPending(): PendingPairing? {
        val blob = store.read("pending") ?: return null
        return try {
            val json = JSONObject(String(cipher.decrypt(Base64.getDecoder().decode(blob))))
            PendingPairing(
                code = json.getString("code"),
                pollToken = json.getString("poll_token"),
                privateKey = json.getString("private_key"),
                displayName = json.getString("display_name"),
                expiresAtMillis = json.getLong("expires_at")
            )
        } catch (error: Throwable) {
            if (ConfigLoadFailure.isCorruption(error)) {
                lastLoadError = null
                clearPending()
            } else {
                lastLoadError = error
            }
            null
        }
    }

    fun clearPending() {
        store.write("pending", null)
    }

    fun clear() {
        store.write("blob", null)
    }
}
