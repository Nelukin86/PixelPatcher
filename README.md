**English** | [Русский](README.ru.md)

# PixelPatcher

[![Platform](https://img.shields.io/badge/Android-14--17%20(API%2034--37)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Permissions](https://img.shields.io/badge/INTERNET%20Permission-None%20(100%25%20Offline)-1A73E8)](#security--privacy)

**PixelPatcher** is a non-root Android utility built with Kotlin, Jetpack Compose, and **Material 3 Expressive** to unlock carrier-restricted **VoLTE, VoWiFi, VoNR, 5G SA/NSA, 3GPP EVS (HD+ Voice), UT/XCAP, and Dual-SIM Backup Calling** on **Google Pixel 6–11 (Tensor / Shannon)** devices running **Android 14–17**.

Unlike minimal config patchers that leave you digging through `adb logcat` when IMS refuses to register, PixelPatcher combines **CarrierConfig overrides**, **persistent `telephony.db` IMS/XCAP APN repair**, and an automated **two-phase Live Test diagnostic engine (VoWiFi IWLAN + VoLTE WWAN)** in a single offline app.

---

## Key Features

### 1. All-in-One Non-Root IMS & APN Configuration
- **Per-SIM control** for Dual SIM (`pSIM + eSIM` / `Dual eSIM`): VoLTE, VoWiFi (+ roaming), VoNR, 5G SA/NSA, UT/XCAP, Dual-SIM Backup Calling (`carrier_cross_sim_ims_available_bool`), 3GPP EVS HD+ Voice, and safe VoWiFi SIP MSS (`1350`).
- **One-Tap Auto-Configure** by `MCC/MNC` with bundled carrier presets ([`carriers.json`](core/telephony/src/main/assets/presets/carriers.json)): MTS (`250-01`), MegaFon (`250-02`), Beeline (`250-99`), T2 / Tele2 (`250-20`), Yota (`250-11`), plus a **Universal 3GPP IMS** profile for carriers worldwide.
- **Android 16 QPR2+ & Android 17 compatible:** uses in-process `am instrument --no-restart` + `UiAutomation.adoptShellPermissionIdentity()` with non-persistent `ICarrierConfigLoader.overrideConfig`, plus persistent `siminfo` VoIMS opt-in and `telephony.db` APNs.
- **Optional SIP User-Agent profile (Expert Mode):** Shannon / Galaxy S26 profile for carriers that filter Pixel devices by User-Agent.
- **APN Tuner & Repair:** audits `content://telephony/carriers`, provisions `ims` / `xcap` (`hos`) APNs with `IPV4V6`, `mtu_v4`/`mtu_v6 = 1420`, and `LTE|IWLAN|NR` bearer bitmasks (`663552`), always saving a **JSON backup** before any write.

### 2. Two-Phase Live Test (`VoWiFi` + `VoLTE`) & 2×2 Verdict Matrix
Runs an automated 4-stage diagnostic pipeline directly on the phone without a PC:
1. **CarrierConfig** — verifies applied VoLTE/VoWiFi/Cross-SIM flags and snapshots original `wfc_ims_enabled` / `wfc_ims_mode`.
2. **IMS Stack** — inspects `dumpsys phone` (`ImsResolver`, `ImsServiceController`, `MMTEL` readiness) and live `MmTelCapabilities`.
3. **Phase A: VoWiFi (IWLAN)** — switches solely via `ISub.setSubscriptionProperty` (`wfc_ims_enabled=1`, `wfc_ims_mode=2`, **never turning Wi-Fi off** so Shizuku/Wireless Debugging stays alive), polls IWLAN IMS PDN (`ipsec*`) and SIP/ePDG registration using timestamp-isolated `logcat -b radio -T`. Skipped cleanly if Wi-Fi is disconnected.
4. **Phase B: VoLTE (WWAN / 4G)** — cleanly isolates the radio log after IWLAN teardown (`wfc_ims_enabled=0`), optionally cycles Airplane Mode (4s) to flush modem retry backoff, and evaluates cellular `VoPS`, `WWAN IMS PDN`, `DataFailCause`, and SIP response codes.
- **Guaranteed rollback:** original `wfc_ims_enabled` and `wfc_ims_mode` are always restored inside `finally { withContext(NonCancellable) }`, even if you cancel or leave the screen.
- **Plain-language 2×2 Verdict Matrix:** immediately distinguishes full OK (`VoWiFi OK + VoLTE OK`), carrier cellular LTE PDN blocks (`VoWiFi OK + VoLTE FAIL`, e.g. `USER_AUTHENTICATION`), Wi-Fi/router IPSec/ePDG blocks (`VoWiFi FAIL + VoLTE OK`, e.g. `SIP 408`), and earliest-layer failures.

### 3. Simple Mode, Expert Mode & Reboot/OTA Watchdog
- **Simple Mode (default):** guided onboarding wizard, native-VoLTE detection (never pushes unnecessary patches), one-tap setup, Live Test, and one-tap **Reset to Stock**.
- **Expert Mode (toggle in Settings):** full searchable `CarrierConfig` key inspector/editor, full APN editor (including `read_only` / `user_editable = 1`), SIP User-Agent selector, and live filtered `logcat -b radio` viewer.
- **Reboot & OTA Watchdog:** monitors `BOOT_COMPLETED` and `Build.FINGERPRINT` changes to automatically re-apply or notify when an Android update or reboot clears temporary overrides.

---

## Requirements

| Requirement | Details |
|---|---|
| **Device** | Google Pixel 6 – Pixel 11 (Tensor / Shannon modem; Dual SIM supported) |
| **Android Version** | Android 14, 15, 16 (incl. QPR2+), or 17 (`minSdk = 34`, `targetSdk = 37`) |
| **Privilege Backend** | [Shizuku](https://shizuku.rikka.app/), Shizuku-Next, or Sui running via Wireless Debugging (UID 2000 / shell) — **no root required** |

---

## Security & Privacy

- **Strictly 100% Offline — Zero `android.permission.INTERNET`:** PixelPatcher **does not request `android.permission.INTERNET`** (nor `ACCESS_NETWORK_STATE`) in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml). It cannot open external network connections or send any telemetry. All privileged operations run locally over Shizuku Binder IPC (`UID 2000`).
- **Automatic PII Masking:** every exported Live Test report and radio log snippet is processed through [`PiiRedactor`](core/diagnostics/src/main/kotlin/com/pixelpatcher/core/diagnostics/PiiRedactor.kt), masking IMEI, IMSI, ICCID, phone numbers, SIP URIs, and IPv4/IPv6 addresses before copying to the clipboard.
- **No System Partition Changes:** never modifies `/system` or `/vendor`, never unlocks the bootloader, and does not affect Google Wallet or Play Integrity.
- **Fully Reversible:** automatic JSON APN backups before modification and one-tap **Reset to Stock** (`overrideConfig(subId, null)` + APN restore).
- **Backup Hardening:** `android:allowBackup="false"` prevents Android cloud backup from exporting local diagnostic or APN snapshots.

---

## Installation (GitHub Releases)

1. Download the latest signed `PixelPatcher-vX.Y.Z-release.apk` from the [**Releases**](https://github.com/Nelukin86/PixelPatcher/releases) page.
2. *(Recommended)* Verify the APK checksum against the `SHA256SUMS.txt` attached to the release:
   ```bash
   sha256sum PixelPatcher-v1.0.0-release.apk
   ```
3. Install the APK on your Pixel (enable *"Install unknown apps"* if prompted).
4. Install and start **Shizuku** (or Shizuku-Next / Sui) via **Developer Options → Wireless Debugging**.
5. Open **PixelPatcher**, follow the 3-step onboarding wizard, and grant Shizuku permission when prompted.
6. Tap **Configure in 1 Tap** on the Overview screen, then run **Live Test** to verify both VoWiFi and VoLTE.

---

## Building from Source

### Prerequisites
- **JDK 17 or JDK 21** (Temurin / OpenJDK)
- **Android SDK** with **Android 17 (`compileSdk 37.1`)** and Build Tools `36.0.0+`
- Gradle Wrapper (`./gradlew` / `gradlew.bat`, bundled — Gradle `9.5.1`)

### Debug Build & Unit Tests
```bash
git clone https://github.com/Nelukin86/PixelPatcher.git
cd PixelPatcher

# Run all 59 unit tests across 21 suites
./gradlew testDebugUnitTest

# Assemble debug APK
./gradlew assembleDebug
```

### Signed Release (R8) Build
Release builds have `isMinifyEnabled = true`, `isShrinkResources = true`, and V2/V3 signing enabled. Signing credentials are **never** hardcoded in the repository.

**Option A — Local `keystore.properties` (ignored by Git):**
1. Copy [`keystore.properties.example`](keystore.properties.example) to `keystore.properties`:
   ```properties
   storeFile=keystore/pixelpatcher-release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=pixelpatcher
   keyPassword=YOUR_KEY_PASSWORD
   ```
2. Run:
   ```bash
   ./gradlew assembleRelease
   ```

**Option B — Environment Variables (recommended for CI):**
```bash
export RELEASE_STORE_FILE=/path/to/pixelpatcher-release.jks
export RELEASE_STORE_PASSWORD=...
export RELEASE_KEY_ALIAS=pixelpatcher
export RELEASE_KEY_PASSWORD=...
./gradlew assembleRelease
```

The signed APK is generated at `app/build/outputs/apk/release/app-release.apk`.

---

## Architecture

Clean Architecture + MVI (`ViewModel`, `StateFlow`, `SharedFlow`, Hilt, Coroutines) split into 5 Gradle modules:

| Module | Responsibility |
|---|---|
| `:app` | Jetpack Compose Material 3 Expressive screens (`Onboarding`, `Dashboard`, `Diagnostics`, `ApnTuner`, `Settings`, `Expert`), Hilt graph, Boot/OTA Watchdog |
| `:core:designsystem` | `MaterialExpressiveTheme`, Monet dynamic colors, custom Material Symbols vector icons, expressive shared components |
| `:core:privilege` | `PrivilegeBridge` abstraction, Shizuku/Sui AIDL `PixelShellUserService` (`ParcelFileDescriptor` streaming pipes), loopback-guarded Local ADB adapter stub |
| `:core:telephony` | `CarrierConfig` engine, Android 16/17 `PixelInstrumentation` delegation, `telephony.db` APN tuner & JSON backup/restore, `carriers.json` presets |
| `:core:diagnostics` | Two-phase `LiveDiagnosticsOrchestrator`, AOSP/Shannon `dumpsys` & `logcat -b radio` parsers, 2×2 `VerdictMapper`, `PiiRedactor` |

---

## Credits & References

PixelPatcher is an independent clean-room Kotlin implementation inspired by the technical research of the Android / Pixel IMS community:
- [kyujin-cho/pixel-volte-patch](https://github.com/kyujin-cho/pixel-volte-patch) & [tdrkDev/pixel-volte-patch](https://github.com/tdrkDev/pixel-volte-patch) — `ICarrierConfigLoader.overrideConfig` foundations & Android 16 QPR2+ fixes
- [4plashy-disprized/pixel-ims-apn-tuner](https://github.com/4plashy-disprized/pixel-ims-apn-tuner) — `telephony.db` IMS/XCAP APN bitmasks, MTU & persistent opt-in techniques
- [RikkaApps/Shizuku-API](https://github.com/RikkaApps/Shizuku-API) (MIT) — Non-root shell UserService transport
- [LSPosed/AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) (Apache-2.0) — Hidden API reflection support

---

## License

Copyright (c) 2026 Nelukin86

PixelPatcher is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public License v3.0** as published by the Free Software Foundation. See the [LICENSE](LICENSE) file for full details.
