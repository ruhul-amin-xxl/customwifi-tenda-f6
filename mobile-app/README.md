# CustomWiFi — Native Android App for Tenda F6 Minimal OS

> Created by **Ruhul Amin Bokshi**

A **real native Android app** (`com.customwifi.tendaf6`, Kotlin + Jetpack Compose,
Material 3) for managing your Tenda F6 Minimal OS router. **No WebView** — every
screen is native Compose UI talking directly to the router's goform APIs.

## Screenshots

Rendered previews of the native UI (also in [`../docs/screenshots/`](../docs/screenshots/)):

| Login | Dashboard | Devices | Wi-Fi | System | Themes |
|---|---|---|---|---|---|
| ![Login](../docs/screenshots/app-login.png) | ![Dashboard](../docs/screenshots/app-dashboard.png) | ![Devices](../docs/screenshots/app-devices.png) | ![Wi-Fi](../docs/screenshots/app-wifi.png) | ![System](../docs/screenshots/app-system.png) | ![Themes](../docs/screenshots/app-themes.png) |

## Screens

- **Login** — router address (default `192.168.1.1`), admin password, auto-find
  the router on Wi-Fi (UDP DNS probe + `/24` scan, verified via `/manifest.json`
  so an upstream stock Tenda router is never mistaken for your F6).
- **10 design themes** — Teal (default, Tether-style), Ocean Blue, Crimson, Violet, Forest, Night, Sunset, Rose, Amber, Midnight; pick in System tab, persisted on the phone.
- **Dashboard** — network map (Internet → CustomWiFi → Devices), live connection status with pulsing indicator, device count,
  download/upload speed, live traffic graph, WAN IP/gateway/DNS/MAC/uptime.
- **Devices** — search, rename, per-device QoS download/upload limits,
  block/unblock (verified eCos tab-order `qosList`).
- **Wi-Fi** — SSID, security, password, hide SSID, AP isolation, 802.11 mode,
  channel, bandwidth, transmit power, guest network, WPS pairing, radio
  schedule, operating-mode status.
- **Network** — WAN DHCP/PPPoE/Static + MAC clone, port forwarding, DMZ/UPnP, DDNS.
- **System** — LAN IP/mask, DHCP pool, primary/secondary DNS (AdGuard
  `94.140.14.14` / `94.140.15.15` ready) with the v1.1.0 endpoint fallback,
  admin password change, config backup/restore (`.cfg`), firmware flashing
  (`.bin`) from the phone, system log, reboot, factory reset, sign out.

## How it talks to the router

Native implementation of the stock protocol (mirrors `overlay/www/crypto.js`
and `app.js`):

1. `GET goform/getstok` → 32-hex salt.
2. Login hash `md5(base64(password) + salt)`, sent as AES-128-CBC `__enc`
   (key = `AbDu2ZdTFut6eQ7f` XOR salt) to `POST /login/Auth`; session cookie kept.
3. Normal goform POSTs use the static-key AES `__enc` transport, exactly like a
   freshly loaded web console page.
4. Honest errors: router `errCode`/HTTP status is shown, an empty reply is
   reported as "not confirmed", and session expiry returns to the login screen.

## Build

Requires JDK 17, Gradle 8.7 and Android SDK Platform 34:

```bash
cd mobile-app
gradle testDebugUnitTest assembleDebug
# Output APK: app/build/outputs/apk/debug/app-debug.apk
```

Or use the GitHub Actions workflow in `../ci/build-android-apk.yml`
(move it to `.github/workflows/` in your fork) and download the
`CustomWiFi-TendaF6-debug-apk` artifact. Android 7.0+ (`minSdk 24`).

Connect your phone to the Tenda F6 Wi-Fi, open the app, sign in with the
router admin password — done.
