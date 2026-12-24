package com.smarthome.lan.cloud

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class CloudDevice(
    val id: String,
    val name: String,
    val protocol: String, // "xiaomi" | "tuya"
    val ip: String,
    val tokenOrKey: String,
    val modelOrCategory: String,
    val tuyaVersion: String? = null,
)

data class QrLoginSession(
    val qrUrl: String,
    val loginUrl: String,
    val lpUrl: String,
    val timeoutSec: Int,
    val qrBitmap: Bitmap?,
    val deviceId: String,
)

data class XiaomiAuthSession(
    val ssecurity: String,
    val userId: String,
    val location: String,
    val deviceId: String,
)

sealed class CloudResult<out T> {
    data class Success<T>(val data: T) : CloudResult<T>()
    data class Error(val message: String) : CloudResult<Nothing>()
}

/**
 * Pure-Kotlin Xiaomi Cloud (Mi Home) QR Code login & device token fetcher.
 * Follows the Xiaomi-cloud-tokens-extractor flow:
 *   1. GET /longPolling/loginUrl  -> qr, loginUrl, lp, timeout
 *   2. GET lp (long polling)      -> ssecurity, userId, location
 *   3. GET location               -> serviceToken cookie
 *   4. POST /home/device_list     -> devices + 32-hex miIO local tokens
 */
object XiaomiCloudClient {
    val REGIONS = listOf("sg", "cn", "de", "us", "ru", "in", "tw")

    fun startQrLogin(): CloudResult<QrLoginSession> {
        return try {
            val deviceId = randomDeviceId()
            val dc = System.currentTimeMillis()
            val url = "https://account.xiaomi.com/longPolling/loginUrl" +
                "?_group=DEFAULT&_qrsize=240" +
                "&qs=%3Fsid%3Dxiaomiio%26_json%3Dtrue" +
                "&bizDeviceType=" +
                "&callback=https%3A%2F%2Fsts.api.io.mi.com%2Fsts" +
                "&_hasLogo=false&theme=&sid=xiaomiio" +
                "&needTheme=false&showActiveX=false" +
                "&serviceParam=%7B%22checkSafePhone%22%3Afalse%2C%22checkSafeAddress%22%3Afalse%2C%22lsrp_score%22%3A0.0%7D" +
                "&_local=en_US&_sign=2%26V1_passport%261%3A0&_dc=$dc"
            val resp = httpGet(url, "deviceId=$deviceId; sdkVersion=accountsdk-18.8.15")
            val json = stripXiaomiPrefix(resp.body)
            val qrUrl = json.optString("qr")
            val lpUrl = json.optString("lp")
            val loginUrl = json.optString("loginUrl")
            val timeoutSec = json.optInt("timeout", 120)
            if (qrUrl.isEmpty() || lpUrl.isEmpty()) {
                val desc = json.optString("desc", resp.body.take(200))
                return CloudResult.Error("Không lấy được mã QR từ Xiaomi: $desc")
            }

            // Download QR image bytes directly so UI can display it natively
            val qrBitmap = runCatching { downloadBitmap(qrUrl) }.getOrNull()
            CloudResult.Success(
                QrLoginSession(
                    qrUrl = qrUrl,
                    loginUrl = loginUrl.ifEmpty { qrUrl },
                    lpUrl = lpUrl,
                    timeoutSec = timeoutSec,
                    qrBitmap = qrBitmap,
                    deviceId = deviceId,
                ),
            )
        } catch (e: Exception) {
            CloudResult.Error("Lỗi khởi tạo QR Xiaomi: ${e.message ?: e::class.java.simpleName}")
        }
    }

    /**
     * Long-polls Xiaomi's `lp` URL until the user confirms login in Mi Home
     * or the QR code expires.
     */
    fun pollQrLogin(session: QrLoginSession): CloudResult<XiaomiAuthSession> {
        return try {
            val readMs = (session.timeoutSec.coerceIn(15, 120)) * 1000
            val resp = httpGet(
                session.lpUrl,
                "deviceId=${session.deviceId}; sdkVersion=accountsdk-18.8.15",
                readTimeoutMs = readMs,
            )
            val json = stripXiaomiPrefix(resp.body)
            val ssecurity = json.optString("ssecurity")
            val userId = json.optString("userId")
            val location = json.optString("location")
            if (ssecurity.isEmpty() || location.isEmpty()) {
                val desc = json.optString("desc", "Mã QR hết hạn hoặc chưa được xác nhận.")
                return CloudResult.Error(desc)
            }
            CloudResult.Success(
                XiaomiAuthSession(
                    ssecurity = ssecurity,
                    userId = userId,
                    location = location,
                    deviceId = session.deviceId,
                ),
            )
        } catch (e: java.net.SocketTimeoutException) {
            CloudResult.Error("Mã QR đã hết hạn. Vui lòng nhấn Làm mới mã QR.")
        } catch (e: Exception) {
            CloudResult.Error("Lỗi kiểm tra QR Xiaomi: ${e.message ?: e::class.java.simpleName}")
        }
    }

    fun fetchDevicesWithSession(auth: XiaomiAuthSession, region: String): CloudResult<List<CloudDevice>> {
        return try {
            val step3Resp = httpGet(auth.location, null)
            val serviceToken = step3Resp.cookies["serviceToken"]
            if (serviceToken.isNullOrEmpty()) {
                return CloudResult.Error("Không nhận được serviceToken từ Xiaomi STS.")
            }

            val apiBase = if (region == "cn") "https://api.io.mi.com/app" else "https://$region.api.io.mi.com/app"
            val path = "/home/device_list"
            val payload = JSONObject().put("getVirtualModel", false).put("getHuamiDevices", 0).toString()
            val nonce = generateNonce()
            val signedNonce = signNonce(auth.ssecurity, nonce)
            val signature = generateSignature(path, signedNonce, nonce, payload)

            val apiForm = buildString {
                append("signature=").append(urlEnc(signature))
                append("&_nonce=").append(urlEnc(nonce))
                append("&data=").append(urlEnc(payload))
            }
            val cookie = "userId=${auth.userId}; serviceToken=$serviceToken; yetAnotherServiceToken=$serviceToken; locale=en_US; timezone=GMT%2B07%3A00; is_daylight=0; channel=MI_APP_STORE"
            val apiResp = httpPost(
                "$apiBase$path",
                apiForm,
                cookie,
                extraHeaders = mapOf(
                    "x-xiaomi-protocal-flag-cli" to "PROTOCAL-HTTP2",
                    "User-Agent" to "Android-7.1.1-1.0.0-ONEPLUS A3010-136-${auth.deviceId} APP/xiaomi.smarthome APPV/62830",
                ),
            )
            val json = JSONObject(apiResp.body)
            if (json.optInt("code", -1) != 0) {
                return CloudResult.Error("Xiaomi API lỗi (${json.optInt("code")}): ${json.optString("message")}")
            }

            val list = json.optJSONObject("result")?.optJSONArray("list")
            val devices = mutableListOf<CloudDevice>()
            if (list != null) {
                for (i in 0 until list.length()) {
                    val obj = list.getJSONObject(i)
                    val token = obj.optString("token")
                    if (token.isEmpty()) continue
                    devices.add(
                        CloudDevice(
                            id = obj.optString("did"),
                            name = obj.optString("name", obj.optString("model", "Xiaomi Device")),
                            protocol = "xiaomi",
                            ip = obj.optString("localip", ""),
                            tokenOrKey = token,
                            modelOrCategory = obj.optString("model", ""),
                        ),
                    )
                }
            }
            CloudResult.Success(devices)
        } catch (e: Exception) {
            CloudResult.Error("Lỗi lấy danh sách thiết bị Xiaomi: ${e.message ?: e::class.java.simpleName}")
        }
    }

    private fun downloadBitmap(urlStr: String): Bitmap? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 10000
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { BitmapFactory.decodeStream(it) }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun stripXiaomiPrefix(body: String): JSONObject {
        val clean = body.removePrefix("&&&START&&&").trim()
        return JSONObject(clean)
    }

    private fun randomDeviceId(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val r = SecureRandom()
        return (1..16).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    private fun generateNonce(): String {
        val r = SecureRandom()
        val salt = ByteArray(8).also { r.nextBytes(it) }
        val minutes = (System.currentTimeMillis() / 60000L).toInt()
        val buf = ByteBuffer.allocate(12).put(salt).putInt(minutes)
        return Base64.getEncoder().encodeToString(buf.array())
    }

    private fun signNonce(ssecurity: String, nonce: String): String {
        val secBytes = Base64.getDecoder().decode(ssecurity)
        val nonceBytes = Base64.getDecoder().decode(nonce)
        val sha = MessageDigest.getInstance("SHA-256")
        sha.update(secBytes)
        sha.update(nonceBytes)
        return Base64.getEncoder().encodeToString(sha.digest())
    }

    private fun generateSignature(path: String, signedNonce: String, nonce: String, data: String): String {
        val msg = "$path&$signedNonce&$nonce&data=$data"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(Base64.getDecoder().decode(signedNonce), "HmacSHA256"))
        return Base64.getEncoder().encodeToString(mac.doFinal(msg.toByteArray(Charsets.UTF_8)))
    }

    private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

internal data class SimpleHttpResponse(
    val code: Int,
    val body: String,
    val cookies: Map<String, String>,
)

internal fun httpGet(
    urlStr: String,
    cookie: String?,
    extraHeaders: Map<String, String> = emptyMap(),
    readTimeoutMs: Int = 15000,
): SimpleHttpResponse {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10000
        readTimeout = readTimeoutMs
        instanceFollowRedirects = false
        if (!cookie.isNullOrEmpty()) setRequestProperty("Cookie", cookie)
        extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
    }
    return readHttpResponse(conn)
}

internal fun httpPost(
    urlStr: String,
    formBody: String,
    cookie: String?,
    extraHeaders: Map<String, String> = emptyMap(),
): SimpleHttpResponse {
    val bytes = formBody.toByteArray(Charsets.UTF_8)
    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 10000
        readTimeout = 15000
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        setRequestProperty("Content-Length", bytes.size.toString())
        if (!cookie.isNullOrEmpty()) setRequestProperty("Cookie", cookie)
        extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
        outputStream.use { it.write(bytes) }
    }
    return readHttpResponse(conn)
}

private fun readHttpResponse(conn: HttpURLConnection): SimpleHttpResponse {
    val code = conn.responseCode
    val stream = if (code in 200..399) conn.inputStream else conn.errorStream
    val body = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: ""
    val cookies = mutableMapOf<String, String>()
    conn.headerFields?.forEach { (k, v) ->
        if (k != null && k.equals("Set-Cookie", ignoreCase = true)) {
            v.forEach { header ->
                val pair = header.substringBefore(";").split("=", limit = 2)
                if (pair.size == 2) cookies[pair[0].trim()] = pair[1].trim()
            }
        }
    }
    conn.disconnect()
    return SimpleHttpResponse(code, body, cookies)
}
