# Smart Home LAN

A local-only, offline-first smart home control app. It discovers and
controls Xiaomi (miIO) and Tuya-protocol devices **strictly over your LAN**
— there is no cloud account, no internet dependency, and (on Android) no
`INTERNET` permission at all, so the OS itself blocks any accidental
external traffic.

## Architecture

```
smarthome-lan/
├── core/              Rust, platform-agnostic. No UI, no Android/iOS
│   │                  knowledge. This is the part that's reusable on
│   │                  macOS/desktop later.
│   ├── network/
│   │   ├── guard.rs       Hard gate: every socket target must be a
│   │   │                  private/link-local IP or the call is rejected.
│   │   └── scanner.rs     Subnet sweep + mDNS listen for discovery.
│   ├── protocols/
│   │   ├── miio.rs        Xiaomi miIO: handshake, token-derived AES-128-CBC.
│   │   └── tuya.rs        Tuya local protocol v3.1/3.3/3.4, AES-128-ECB.
│   ├── device/
│   │   ├── models.rs      DehumidifierState, WifiRepeaterState, etc.
│   │   └── manager.rs     Ties registry + protocol drivers + polling
│   │                      together; the one API surface FFI calls into.
│   └── config.rs          Local JSON device registry (IPs/keys/tokens),
│                           read/written only to a path the host app gives it.
│
├── ffi-android/       Thin UniFFI boundary exposing core::DeviceManager
│                      to Kotlin. Zero business logic lives here.
│
└── android/           Kotlin + Jetpack Compose app (mobile-first UI).
    └── app/src/main/java/com/smarthome/lan/
        ├── SmartHomeApp.kt        Holds the SmartHomeClient singleton.
        ├── MainActivity.kt
        ├── viewmodel/             DashboardViewModel: polling, actions.
        └── ui/                    Dashboard, device cards, controls,
                                   settings modal, discovery screen.
```

**Why this split works for "Android first, cross-platform later":** the
`core` crate never imports anything Android-specific. A future macOS/
desktop app only needs a new thin FFI crate (e.g. via `uniffi` Swift
bindings, or a plain Rust GUI) sitting next to `ffi-android` — none of the
scanner, protocol, or device-manager code changes.

## Privacy / offline guarantees (how they're actually enforced, not just claimed)

1. **`network::guard::assert_local_target`** — every single socket this
   codebase opens (UDP for miIO, TCP for Tuya, UDP multicast for mDNS)
   passes its destination through this check first. Anything outside
   RFC1918 / loopback / link-local / multicast is rejected before a packet
   is sent. See `core/src/network/guard.rs` and its unit tests.
2. **No `INTERNET` permission** in `AndroidManifest.xml`. This is enforced
   by Android itself — even a bug in this code, or a compromised
   dependency, cannot open a socket to the public internet from this app.
3. **`network_security_config.xml`** further restricts cleartext traffic
   (which miIO/Tuya need, since they're payload-encrypted but not
   TLS-wrapped) to private IP ranges only.
4. **No analytics, no crash reporting SDKs, no update checks.** The device
   registry (IPs, tokens, local keys) is a JSON file under the app's
   private `filesDir`, never uploaded anywhere, and excluded from Android
   auto-backup (`android:allowBackup="false"`).
5. The dashboard's **LAN Online / Offline Only** badge reflects LAN
   reachability only — it is never a proxy for "connected to the
   internet," because the app has no use for the internet in the first
   place.

## Getting local tokens/keys (no cloud calls involved)

- **Xiaomi miIO token (16 bytes/32 hex chars):** extracted locally from
  your own device/account data — e.g. from an Android backup of the Mi
  Home app's databases, or from the token shown during local-network
  pairing on some firmware. This app never contacts Xiaomi's cloud to
  fetch it; you supply it once in the "Add device" sheet.
- **Tuya `local_key`:** likewise pulled from your own local Tuya/Smart
  Life app data (its local device cache stores it) or a local extraction
  tool you run yourself. Supply the device id, local key, IP and protocol
  version (3.1/3.3/3.4 — check what your device negotiates; 3.3 is most
  common) in the same sheet.
- Both of these are "bring your own credential" by design — the app's job
  is to *use* them entirely on-LAN, not to obtain them from any vendor
  cloud.

## Building

### Rust core + FFI (sanity check, any platform)

```bash
cd core && cargo build && cargo test
cd ../ffi-android && cargo build
```

### Android

One-time setup:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
# Android Studio with SDK + NDK installed, ANDROID_NDK_HOME set.
```

Then from `android/`:

```bash
./gradlew assembleDebug
```

This runs two Gradle tasks automatically before the Kotlin build
(`app/build.gradle.kts`):

1. `cargoNdkBuild` — cross-compiles `smarthome-ffi-android` for
   arm64-v8a/armeabi-v7a/x86_64 into `app/src/main/jniLibs/`.
2. `uniffiGenerateKotlin` — runs the crate's own `uniffi-bindgen` binary to
   emit the Kotlin bindings (`uniffi.smarthome_ffi.*`) the UI code imports.

Install on a device on the same Wi-Fi as your devices and open the app —
it defaults the discovery screen to your phone's own subnet.

## Datapoint (DP) mapping for Tuya devices

Tuya doesn't standardize DP numbers across manufacturers. `DeviceEntry`
has a `dp_overrides` map (device-settings modal exposes this as advanced
fields in a future iteration) so you can remap `power`/`target_humidity`/
`mode`/etc. to whatever DPs your specific dehumidifier actually uses —
defaults (`1`,`2`,`3`,`4`,`5`,`6`) match the most common Tuya dehumidifier
profile but should be verified against your device (many LAN-protocol
debugging tools can show you the live DP map on first connect).

## IR blaster codes

`protocols::tuya::send_ir_code` sends an already-learned, base64-encoded
IR pulse train through a Tuya IR hub's `send_ir` DP. Learning new codes
(pressing a physical remote at the hub to capture its signal) is a
separate "study mode" DP flow that's local-only too; this scaffold wires
up *sending* learned codes end-to-end and documents where the "teach a
new button" flow plugs in (`DeviceManager::send_ir_command`, keyed by
`dp_overrides["ir:<name>"]` today — a dedicated learn-mode API is the
natural next addition).

## What's intentionally left as a documented next step

- Tuya protocol 3.4's session-key HMAC handshake (3.1/3.3 fixed-key flow
  is fully implemented; 3.4 devices need the extra negotiation step before
  DP get/set — the framing code is identical once you have the session
  key).
- A dedicated "teach IR button" UI flow (the wire-level `send` path is
  done; `study`/learn-mode capture is a short follow-up).
- Editing an existing device's full config from the dashboard (the
  settings modal supports add/edit, but the dashboard's edit entry point
  currently needs the id wired through a registry lookup — see the
  `onEditDevice` TODO comment in `DashboardScreen.kt`).
