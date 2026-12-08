package com.nyota.tv.protection.api

import com.nyota.tv.BuildConfig
import com.nyota.tv.protection.model.TunnelConfig
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL

class NyotaControlClient(
    private val baseUrl: String = BuildConfig.NYOTA_API_BASE_URL
) : NyotaApi {

    private fun epochMillis(value: String): Long = runCatching {
        java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli()
    }.getOrElse {
        java.time.LocalDateTime.parse(value)
            .toInstant(java.time.ZoneOffset.UTC)
            .toEpochMilli()
    }

    private fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        bearer: String? = null
    ): JSONObject {
        val connection = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/json")
            bearer?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
            when {
                status == 401 -> throw ApiException.Unauthorized()
                status == 404 -> throw ApiException.NotFound()
                status == 409 -> throw ApiException.Conflict()
                status == 429 -> throw ApiException.RateLimited()
                status in 500..599 -> throw ApiException.ServerError()
                status !in 200..299 -> throw ApiException.MalformedResponse()
            }
            return runCatching { JSONObject(text) }.getOrElse {
                throw ApiException.MalformedResponse()
            }
        } catch (error: ApiException) {
            throw error
        } catch (error: Exception) {
            throw ApiException.NetworkError()
        } finally {
            connection.disconnect()
        }
    }

    override fun requestPairing(
        displayName: String,
        publicKey: String,
        appVersion: String,
        androidVersion: String
    ): PairingCreated {
        val body = JSONObject()
            .put("display_name", displayName)
            .put("device_public_key", publicKey)
            .put("app_version", appVersion)
            .put("android_version", androidVersion)
        val json = request("POST", "/api/v1/enrolment/pairings", body)
        return PairingCreated(
            code = json.getString("code"),
            pollToken = json.getString("poll_token"),
            expiresAtMillis = epochMillis(json.getString("expires_at"))
        )
    }

    override fun pollPairing(code: String, pollToken: String): PairingPoll {
        val json = request("GET", "/api/v1/enrolment/pairings/$code", bearer = pollToken)
        val expires = json.optString("expires_at").takeIf { it.isNotBlank() }
            ?.let { epochMillis(it) } ?: 0L
        return when (json.getString("status")) {
            "pending" -> PairingPoll.Pending(expires)
            "approved" -> PairingPoll.Approved(json.getString("enrolment_token"), expires)
            "delivered" -> PairingPoll.Delivered
            "denied" -> PairingPoll.Denied
            "expired" -> PairingPoll.Expired
            else -> throw ApiException.MalformedResponse()
        }
    }

    override fun redeem(
        token: String,
        displayName: String,
        publicKey: String,
        appVersion: String,
        androidVersion: String
    ): EnrolmentResult {
        val body = JSONObject()
            .put("token", token)
            .put("display_name", displayName)
            .put("device_public_key", publicKey)
            .put("app_version", appVersion)
            .put("android_version", androidVersion)
        val json = request("POST", "/api/v1/enrolment/redeem", body)
        val config = json.getJSONObject("config")
        return EnrolmentResult(
            apiToken = json.getString("api_token"),
            config = TunnelConfig(
                serverPublicKey = config.getString("server_public_key"),
                endpoint = config.getString("endpoint"),
                address = config.getString("address"),
                dns = config.getString("dns"),
                allowedIps = config.getString("allowed_ips"),
                persistentKeepalive = config.getInt("persistent_keepalive"),
                configVersion = config.getInt("config_version"),
                policy = config.getString("policy")
            )
        )
    }

    override fun fetchConfig(apiToken: String): TunnelConfig {
        val json = request("GET", "/api/v1/device/config", bearer = apiToken)
        return TunnelConfig(
            serverPublicKey = json.getString("server_public_key"),
            endpoint = json.getString("endpoint"),
            address = json.getString("address"),
            dns = json.getString("dns"),
            allowedIps = json.getString("allowed_ips"),
            persistentKeepalive = json.getInt("persistent_keepalive"),
            configVersion = json.getInt("config_version"),
            policy = json.getString("policy")
        )
    }

    override fun sendHeartbeat(apiToken: String, vpnState: String, dnsState: String): Int {
        val body = JSONObject()
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("android_version", android.os.Build.VERSION.RELEASE ?: "unknown")
            .put("vpn_state", vpnState)
            .put("dns_state", dnsState)
        return request("POST", "/api/v1/device/heartbeat", body, apiToken)
            .getInt("config_version")
    }
}
