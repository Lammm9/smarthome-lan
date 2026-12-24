package com.smarthome.lan.cloud

import org.json.JSONObject
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin Tuya IoT OpenAPI v2.0 client.
 * Fetches local_key values for devices using your Tuya IoT Platform
 * Access ID + Access Secret (and either User UID or a single Device ID).
 */
object TuyaCloudClient {
    val REGIONS = listOf(
        "us" to "https://openapi.tuyaus.com",
        "eu" to "https://openapi.tuyaeu.com",
        "cn" to "https://openapi.tuyacn.com",
        "in" to "https://openapi.tuyain.com",
        "sg" to "https://openapi-sg.iotbing.com",
    )

    fun fetchDevices(
        regionCode: String,
        accessId: String,
        accessSecret: String,
        uidOrDeviceId: String,
    ): CloudResult<List<CloudDevice>> {
        return try {
            val baseUrl = REGIONS.firstOrNull { it.first == regionCode }?.second ?: "https://openapi.tuyaus.com"
            val idTrim = accessId.trim()
            val secTrim = accessSecret.trim()
            val targetTrim = uidOrDeviceId.trim()

            // Step 1: get access_token
            val tokenPath = "/v1.0/token?grant_type=1"
            val tokenResp = signedGet(baseUrl, tokenPath, idTrim, secTrim, accessToken = null)
            val tokenJson = JSONObject(tokenResp.body)
            if (!tokenJson.optBoolean("success", false)) {
                return CloudResult.Error("Tuya token lỗi: ${tokenJson.optString("msg", tokenResp.body)}")
            }
            val accessToken = tokenJson.getJSONObject("result").getString("access_token")

            // Step 2: fetch by UID (all devices) or fallback to single Device ID
            val devices = mutableListOf<CloudDevice>()
            val uidPath = "/v1.0/users/$targetTrim/devices"
            val uidResp = signedGet(baseUrl, uidPath, idTrim, secTrim, accessToken)
            val uidJson = JSONObject(uidResp.body)

            if (uidJson.optBoolean("success", false)) {
                val arr = uidJson.optJSONArray("result")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        parseTuyaDevice(arr.getJSONObject(i))?.let { devices.add(it) }
                    }
                }
            } else {
                // Try treating input as a single Device ID
                val devPath = "/v1.0/devices/$targetTrim"
                val devResp = signedGet(baseUrl, devPath, idTrim, secTrim, accessToken)
                val devJson = JSONObject(devResp.body)
                if (!devJson.optBoolean("success", false)) {
                    return CloudResult.Error("Tuya API lỗi: ${devJson.optString("msg", devResp.body)}")
                }
                devJson.optJSONObject("result")?.let { parseTuyaDevice(it) }?.let { devices.add(it) }
            }

            CloudResult.Success(devices)
        } catch (e: Exception) {
            CloudResult.Error("Lỗi kết nối Tuya OpenAPI: ${e.message ?: e::class.java.simpleName}")
        }
    }

    private fun parseTuyaDevice(obj: JSONObject): CloudDevice? {
        val localKey = obj.optString("local_key")
        val id = obj.optString("id")
        if (id.isEmpty() || localKey.isEmpty()) return null
        return CloudDevice(
            id = id,
            name = obj.optString("name", "Tuya Device"),
            protocol = "tuya",
            ip = obj.optString("ip", ""),
            tokenOrKey = localKey,
            modelOrCategory = obj.optString("category", ""),
            tuyaVersion = "3.3",
        )
    }

    private fun signedGet(
        baseUrl: String,
        path: String,
        accessId: String,
        accessSecret: String,
        accessToken: String?,
    ): SimpleHttpResponse {
        val t = System.currentTimeMillis().toString()
        val contentHash = sha256Hex("")
        val stringToSign = "GET\n$contentHash\n\n$path"
        val signPayload = if (accessToken == null) {
            "$accessId$t$stringToSign"
        } else {
            "$accessId$accessToken$t$stringToSign"
        }
        val sign = hmacSha256Upper(accessSecret, signPayload)
        val headers = mutableMapOf(
            "client_id" to accessId,
            "sign" to sign,
            "t" to t,
            "sign_method" to "HMAC-SHA256",
        )
        if (accessToken != null) headers["access_token"] = accessToken
        return httpGet("$baseUrl$path", cookie = null, extraHeaders = headers)
    }

    private fun sha256Hex(input: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun hmacSha256Upper(secret: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02X".format(it) }
    }
}
