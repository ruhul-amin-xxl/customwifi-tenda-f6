# CustomWiFi — Mobile App for Tenda F6 Minimal OS

> Created by **Ruhul Amin Bokshi**

Native Android companion app (`com.customwifi.tendaf6`) built for your Tenda F6 Minimal OS (`http://customwifi.com/`).

## Features
- **Default Login Link:** Connects directly to `http://customwifi.com/` (and registers an Android deep link for `http://customwifi.com/`).
- **Auto-Discovery:** Checks your last saved address → `http://customwifi.com/` → active Wi-Fi default gateway → `192.168.0.1`, with one-tap manual entry for Repeater mode IPs (e.g. `192.168.0.108`).
- **Full Router Control:** Status, Connected Devices + Block/Unblock, Internet (DHCP/PPPoE/Static + MAC Clone), Wi-Fi + Second/Guest SSID + Repeater/WISP/AP scanner, Admin Password, Reboot, Factory Reset.
- **Native File Uploads & Downloads:** Supports `.bin` firmware flashing, `.cfg` config restore, and direct download of `RouterCfm.cfg` & `RouterSystem.log` (with active session cookie forwarding) to Android **Downloads**.
- **Cleartext LAN HTTP Enabled:** Configured via `network_security_config.xml` so Android 9–14 allows local `http://customwifi.com/` and LAN IP access cleanly.

## Option 1 — Instant Use on Android & iPhone (Zero Build Needed)
After flashing the updated `out/tenda-f6-minimal-os.bin`:
1. Open **`http://customwifi.com/`** in Chrome (Android) or Safari (iPhone).
2. Tap **Menu → Add to Home Screen** (Android) or **Share → Add to Home Screen** (iPhone).
3. It installs the **CustomWiFi** icon and launches full-screen with the mobile bottom navigation bar.

## Option 2 — Build the `.apk` Automatically via GitHub Actions (No Android Studio Needed)
1. Push this project folder to a GitHub repository.
2. Open the **Actions** tab → **Build CustomWiFi Android APK** → **Run workflow**.
3. Download `CustomWiFi-TendaF6-debug-apk` (`app-debug.apk`) and install it on your Android phone.

## Option 3 — Build the `.apk` Locally on Windows / Linux / macOS
Requires **JDK 17**, **Gradle 8.7** (or Android Studio), and **Android SDK Platform 34**:
```bash
cd mobile-app
gradle testDebugUnitTest assembleDebug
# Output APK: mobile-app/app/build/outputs/apk/debug/app-debug.apk
```

> **Build Verified:** Compiled locally with Temurin JDK 17, Gradle 8.7, and Android SDK 34 (`gradle testDebugUnitTest assembleDebug`, `BUILD SUCCESSFUL`). Verified APK copied to `../out/CustomWiFi-TendaF6.apk` (`5.37 MB`, `aapt2` + `apksigner` v2 verified). Install on an Android 7.0+ phone to test live against your router.
