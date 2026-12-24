# Nhà Thông Minh của Lâm (smarthome-lan)

[Tiếng Việt](#tiếng-việt) · [English](#english)

---

## Tiếng Việt

Ứng dụng Android điều khiển thiết bị Xiaomi (miIO) và Tuya trong mạng Wi-Fi nội bộ. **Dự án đang phát triển**, nhiều tính năng chưa hoàn thiện.

### Tình trạng kiểm thử

| Phần | Tình trạng |
|---|---|
| Máy hút ẩm Xiaomi | Đã thử trên thiết bị thật |
| Thiết bị Xiaomi khác | Chưa thử |
| Thiết bị Tuya | Chưa thử |
| Điều khiển IR Tuya | Chưa thử, chưa dùng được trong app |
| Bản build mới nhất | Build được APK debug, chưa thử trên điện thoại |

### Đã có trong code

- Quét thiết bị trong mạng LAN
- Thêm, sửa, xóa thiết bị
- Máy hút ẩm Xiaomi: nguồn, độ ẩm mục tiêu, chế độ, ion plasma, tự làm khô, hẹn giờ tắt (tùy model)
- Máy hút ẩm Tuya giao thức 3.3: nguồn, độ ẩm mục tiêu, chế độ (chưa thử)
- Lấy token/key qua đăng nhập Xiaomi Cloud hoặc Tuya Cloud (tùy chọn)

### Chưa có / đang phát triển

- **IR Tuya:** có sẵn hàm gửi mã, nhưng chưa có màn hình điều khiển, chưa học và lưu được mã
- **Tự động hóa và kịch bản:** mới có màn hình "Sắp ra mắt"
- **Đèn, ổ cắm, quạt, máy lọc không khí, cảm biến:** nhận diện được, chưa điều khiển được
- **Bộ kích sóng Wi-Fi:** chưa hoàn thiện
- **Tuya 3.4:** chưa hỗ trợ
- **Tuya 3.1:** lệnh điều khiển chưa đúng định dạng
- **Máy hút ẩm Tuya:** chế độ hiển thị luôn là Auto; chưa chỉnh được mã DP trong app
- **Mã hóa token/key khi lưu:** chưa có

### Quyền riêng tư

- Điều khiển thiết bị đi qua mạng LAN.
- App **có** quyền `INTERNET`, dùng cho đăng nhập cloud và lấy token/key.
- Token và key lưu **chưa mã hóa** trong bộ nhớ riêng của app. Sao lưu tự động của Android đã tắt.

### Build

Cần: JDK 17 hoặc 21 (Java 26 sẽ lỗi), Android SDK và NDK, Rust, `cargo-ndk`.

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
export JAVA_HOME=/duong-dan-toi/jdk-21
export ANDROID_HOME=/duong-dan-toi/Android/sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/<phien-ban>
cargo test
cd android && ./gradlew assembleDebug
```

APK: `android/app/build/outputs/apk/debug/app-debug.apk`

---

## English

An Android app that controls Xiaomi (miIO) and Tuya devices on your local Wi-Fi network. **This project is under development** and many features are incomplete.

### Testing status

| Part | Status |
|---|---|
| Xiaomi dehumidifier | Tested on real hardware |
| Other Xiaomi devices | Not tested |
| Tuya devices | Not tested |
| Tuya IR control | Not tested, not usable in the app yet |
| Latest build | Debug APK builds, not tested on a phone |

### Implemented in code

- LAN device discovery
- Add, edit and remove devices
- Xiaomi dehumidifier: power, target humidity, mode, plasma ion, auto dry, off timer (depends on model)
- Tuya protocol 3.3 dehumidifier: power, target humidity, mode (not tested)
- Fetching tokens/keys through Xiaomi Cloud or Tuya Cloud login (optional)

### Missing / in development

- **Tuya IR:** a send function exists, but there is no control screen and no way to learn or save codes
- **Automation and scenes:** "Coming soon" screen only
- **Lights, plugs, fans, air purifiers, sensors:** recognised, but cannot be controlled
- **Wi-Fi repeater:** incomplete
- **Tuya 3.4:** not supported
- **Tuya 3.1:** control commands are not in the right format
- **Tuya dehumidifier:** mode always shows Auto; DP numbers cannot be changed in the app
- **Encryption of stored tokens/keys:** not implemented

### Privacy

- Device control goes over the LAN.
- The app **does** request the `INTERNET` permission, used for cloud login and fetching tokens/keys.
- Tokens and keys are stored **unencrypted** in the app's private storage. Android auto backup is disabled.

### Building

Requirements: JDK 17 or 21 (Java 26 fails), Android SDK and NDK, Rust, `cargo-ndk`.

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/Android/sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/<version>
cargo test
cd android && ./gradlew assembleDebug
```

APK: `android/app/build/outputs/apk/debug/app-debug.apk`
