//! Pure-Rust client for Tuya Cloud OpenAPI v1.0.
//!
//! Used strictly on-demand when the user taps "Lấy key từ Tuya Cloud"
//! to retrieve a device's 16-character `local_key`. Once stored in the
//! local registry, all device control stays 100% offline over LAN TCP 6668.

use std::time::{Duration, SystemTime, UNIX_EPOCH};

use hmac::{Hmac, Mac};
use serde::Deserialize;
use sha2::{Digest, Sha256};

type HmacSha256 = Hmac<Sha256>;

const REQUEST_TIMEOUT: Duration = Duration::from_secs(15);

/// Maps a short region code to the corresponding Tuya OpenAPI endpoint.
/// Defaults to Singapore (`sg` -> `https://openapi.tuyasg.com`).
pub fn endpoint_for_region(region: &str) -> &'static str {
    match region.trim().to_lowercase().as_str() {
        "us" => "https://openapi.tuyaus.com",
        "eu" => "https://openapi.tuyaeu.com",
        "cn" => "https://openapi.tuyacn.com",
        "in" => "https://openapi.tuyain.com",
        _ => "https://openapi.tuyasg.com",
    }
}

/// Computes the Tuya OpenAPI v1.0 HMAC-SHA256 signature (uppercase hex).
///
/// Format:
/// - `content_hash = lowercase_hex(SHA256(body))`
/// - `string_to_sign = "{METHOD}\n{content_hash}\n\n{path_and_query}"`
/// - `payload = "{client_id}{access_token_if_any}{timestamp_ms}{string_to_sign}"`
/// - `sign = uppercase_hex(HMAC_SHA256(access_secret, payload))`
pub fn sign_tuya_v1(
    access_id: &str,
    access_secret: &str,
    access_token: Option<&str>,
    timestamp_ms: &str,
    method: &str,
    path_and_query: &str,
    body: &str,
) -> Result<String, String> {
    let mut hasher = Sha256::new();
    hasher.update(body.as_bytes());
    let content_hash = hex::encode(hasher.finalize());

    let string_to_sign = format!("{}\n{}\n\n{}", method.to_uppercase(), content_hash, path_and_query);
    let mut sign_payload = String::new();
    sign_payload.push_str(access_id);
    if let Some(tok) = access_token {
        sign_payload.push_str(tok);
    }
    sign_payload.push_str(timestamp_ms);
    sign_payload.push_str(&string_to_sign);

    let mut mac = HmacSha256::new_from_slice(access_secret.as_bytes())
        .map_err(|e| format!("Khóa Access Secret không hợp lệ: {e}"))?;
    mac.update(sign_payload.as_bytes());
    Ok(hex::encode_upper(mac.finalize().into_bytes()))
}

#[derive(Deserialize)]
struct TuyaEnvelope<T> {
    success: bool,
    msg: Option<String>,
    code: Option<i64>,
    result: Option<T>,
}

#[derive(Deserialize)]
struct TokenResult {
    access_token: String,
}

#[derive(Deserialize)]
struct DeviceInfoResult {
    local_key: String,
}

fn current_timestamp_ms() -> String {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis().to_string())
        .unwrap_or_else(|_| "0".to_string())
}

/// Fetches a Tuya device's `local_key` via Tuya Cloud OpenAPI v1.0:
/// 1. `GET /v1.0/token?grant_type=1`
/// 2. `GET /v1.0/iot-03/devices/{device_id}`
pub async fn fetch_tuya_local_key(
    access_id: String,
    access_secret: String,
    region: String,
    device_id: String,
) -> Result<String, String> {
    let access_id = access_id.trim();
    let access_secret = access_secret.trim();
    let device_id = device_id.trim();

    if access_id.is_empty() || access_secret.is_empty() {
        return Err("Chưa nhập Access ID hoặc Access Secret. Vui lòng cấu hình trong tab Tài khoản.".into());
    }
    if device_id.is_empty() {
        return Err("Chưa nhập Tuya Device ID.".into());
    }

    let base_url = endpoint_for_region(&region);
    let client = reqwest::Client::builder()
        .timeout(REQUEST_TIMEOUT)
        .build()
        .map_err(|e| format!("Không khởi tạo được HTTP client: {e}"))?;

    // Step 1: get access_token
    let token_path = "/v1.0/token?grant_type=1";
    let t1 = current_timestamp_ms();
    let sign1 = sign_tuya_v1(access_id, access_secret, None, &t1, "GET", token_path, "")?;
    let resp1 = client
        .get(format!("{base_url}{token_path}"))
        .header("client_id", access_id)
        .header("t", &t1)
        .header("sign", &sign1)
        .header("sign_method", "HMAC-SHA256")
        .send()
        .await
        .map_err(|e| format!("Lỗi mạng khi kết nối Tuya Cloud ({base_url}): {e}"))?;

    let status1 = resp1.status();
    let body1 = resp1
        .text()
        .await
        .map_err(|e| format!("Không đọc được phản hồi token từ Tuya: {e}"))?;
    let parsed1: TuyaEnvelope<TokenResult> = serde_json::from_str(&body1)
        .map_err(|e| format!("Phản hồi token không hợp lệ (HTTP {status1}): {e}"))?;
    if !parsed1.success {
        let code = parsed1.code.map(|c| c.to_string()).unwrap_or_else(|| "?".into());
        let msg = parsed1.msg.unwrap_or_else(|| "Không rõ lỗi".into());
        return Err(format!("Lấy token Tuya thất bại (mã {code}): {msg}. Kiểm tra lại Access ID, Secret và Region."));
    }
    let access_token = parsed1
        .result
        .ok_or_else(|| "Tuya không trả về access_token.".to_string())?
        .access_token;

    // Step 2: fetch device local_key
    let dev_path = format!("/v1.0/iot-03/devices/{device_id}");
    let t2 = current_timestamp_ms();
    let sign2 = sign_tuya_v1(
        access_id,
        access_secret,
        Some(&access_token),
        &t2,
        "GET",
        &dev_path,
        "",
    )?;
    let resp2 = client
        .get(format!("{base_url}{dev_path}"))
        .header("client_id", access_id)
        .header("access_token", &access_token)
        .header("t", &t2)
        .header("sign", &sign2)
        .header("sign_method", "HMAC-SHA256")
        .send()
        .await
        .map_err(|e| format!("Lỗi mạng khi lấy thông tin thiết bị Tuya: {e}"))?;

    let status2 = resp2.status();
    let body2 = resp2
        .text()
        .await
        .map_err(|e| format!("Không đọc được phản hồi thiết bị từ Tuya: {e}"))?;
    let parsed2: TuyaEnvelope<DeviceInfoResult> = serde_json::from_str(&body2)
        .map_err(|e| format!("Phản hồi thiết bị không hợp lệ (HTTP {status2}): {e}"))?;
    if !parsed2.success {
        let code = parsed2.code.map(|c| c.to_string()).unwrap_or_else(|| "?".into());
        let msg = parsed2.msg.unwrap_or_else(|| "Không rõ lỗi".into());
        return Err(format!("Lấy local_key thất bại (mã {code}): {msg}. Kiểm tra lại Device ID và Region."));
    }
    let local_key = parsed2
        .result
        .ok_or_else(|| "Tuya không trả về local_key cho thiết bị này.".to_string())?
        .local_key;

    if local_key.is_empty() {
        return Err("Tuya trả về local_key rỗng.".into());
    }
    Ok(local_key)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_endpoint_mapping() {
        assert_eq!(endpoint_for_region("sg"), "https://openapi.tuyasg.com");
        assert_eq!(endpoint_for_region("us"), "https://openapi.tuyaus.com");
        assert_eq!(endpoint_for_region("eu"), "https://openapi.tuyaeu.com");
        assert_eq!(endpoint_for_region("cn"), "https://openapi.tuyacn.com");
        assert_eq!(endpoint_for_region("unknown"), "https://openapi.tuyasg.com");
    }

    #[test]
    fn test_sign_tuya_v1_token_and_device() {
        // Compute expected HMAC independently using the exact Tuya v1.0 spec
        let access_id = "test_client_id";
        let secret = "test_secret_key";
        let ts = "1700000000000";
        let empty_sha256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

        let sign_token = sign_tuya_v1(
            access_id,
            secret,
            None,
            ts,
            "GET",
            "/v1.0/token?grant_type=1",
            "",
        )
        .unwrap();
        let expected_payload = format!(
            "{access_id}{ts}GET\n{empty_sha256}\n\n/v1.0/token?grant_type=1"
        );
        let mut mac = HmacSha256::new_from_slice(secret.as_bytes()).unwrap();
        mac.update(expected_payload.as_bytes());
        let expected_sig = hex::encode_upper(mac.finalize().into_bytes());
        assert_eq!(sign_token, expected_sig);
        assert_eq!(sign_token.len(), 64);

        let token = "abc123token";
        let sign_dev = sign_tuya_v1(
            access_id,
            secret,
            Some(token),
            ts,
            "GET",
            "/v1.0/iot-03/devices/bf123456",
            "",
        )
        .unwrap();
        let expected_dev_payload = format!(
            "{access_id}{token}{ts}GET\n{empty_sha256}\n\n/v1.0/iot-03/devices/bf123456"
        );
        let mut mac2 = HmacSha256::new_from_slice(secret.as_bytes()).unwrap();
        mac2.update(expected_dev_payload.as_bytes());
        assert_eq!(sign_dev, hex::encode_upper(mac2.finalize().into_bytes()));
        assert_ne!(sign_token, sign_dev);
    }
}
