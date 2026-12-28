# CustomWiFi — Tenda F6 Minimal OS & Companion Android App

> **Created by Ruhul Amin Bokshi**  
> Hardware-verified custom firmware userland (`748 KiB`) and native Kotlin Android app for the **1 MiB Flash / 8 MiB RAM Tenda F6** (`RTL8196E` + `RTL8192ER`) — zero hardware modifications required.

---

## What's new in v3.0.0

- **Classic Linksys-style UI, approved preview in firmware:** purple `#6666cc` + black tabs, grey status sidebar, purple Save footer — clear and beautiful on phone and PC, mobile sticky two-row nav with every section reachable, no clipping.
- **9 sections:** Network Map, Internet/WISP, Wireless, DNS/Ad-Block, Guest, Devices/QoS + DHCP, NAT/DDNS, Security/Parental, System Tools.
- **Client Name:** set the name the upstream router sees for this router as a client — custom name, **default "Unknown"**, with live "Upstream router will see" preview. Clients behind it stay hidden (private WISP).
- **DNS/Ad-Block** in the main nav, **night mode**, DNS upstream forward port 5353 included.
- Firmware: `out/tenda-f6-minimal-os-v3.0.0.bin` (752 KiB, SHA-256 `b85d0e05ed75024d806c8ef41a391e47eeb3d8368333f67db440d0540b890528`) + TFTP variant. Tests 41 OK.
- **Hardware warning:** only for the old Tenda F6 (RTL8196E + RTL8192ER, 1 MiB flash, stock family V12.01.01.xx, correct stock V12.01.01.63). **Never flash the F6 V5.0 V12.02.02.77 file** — different chip. See [FLASHING.md](FLASHING.md).

| Network Map | Internet / Client Name | DNS/Ad-Block (Night) |
|---|---|---|
| ![Network Map](docs/screenshots/v300-network-map.png) | ![Internet Client Name](docs/screenshots/v300-internet-client-name.png) | ![DNS night](docs/screenshots/v300-dns-night.png) |

| Mobile | Internet | Night Mode |
|---|---|---|
| ![Mobile](docs/screenshots/v300-mobile.png) | ![Internet](docs/screenshots/v300-internet.png) | ![Night](docs/screenshots/v300-night-mode.png) |

## What's new in v1.5.0

- **Standard router layout (web UI):** full-height navy sidebar with the pages you expect on a normal router — Status, Internet, Wireless, LAN, DHCP Server, Connected Devices, Port Forwarding, Parental Controls, Security, System Tools — flat white cards, blue accent, night mode, and the bridge-mode warning with a one-tap **Hide Devices** button on the dashboard. Every v1.4.x feature kept, still inside the ROMFS budget. Firmware: `out/tenda-f6-minimal-os-v1.5.0.bin`.
- **App v2.1.0:** standard blue/navy default theme (10 themes kept), Network Map + Real-Time Traffic dashboard cards, Hide Devices card in bridge mode.

| Dashboard | Dashboard (Night) | Wireless |
|---|---|---|
| ![Dashboard](docs/screenshots/web-dashboard-light.png) | ![Dashboard night](docs/screenshots/web-dashboard-night.png) | ![Wireless](docs/screenshots/web-wireless.png) |

## What's new in v1.4.0

- **Archer-style teal design + night mode (firmware web UI v1.4.0):** clean teal/blue arrangement with deep-teal sidebar, network-map overview and device cards (original design, no third-party branding), plus a 🌙 **Night Mode** toggle in the sidebar, mobile top bar and login page — persisted in `localStorage`. All v1.3.0 features/fixes kept, still inside the ROMFS budget. Firmware: `out/tenda-f6-minimal-os-v1.4.0.bin`.
- **10 app design themes:** Standard (default), Ocean Blue, Crimson, Violet, Forest, Night, Sunset, Rose, Amber and Midnight — pick in the app's System tab, saved on the phone; the whole UI recolors instantly. Dashboard also gains a Tether-style network map (Internet → CustomWiFi → Devices).
- **Real native Android app (no WebView):** the companion app was rebuilt from scratch in Kotlin + Jetpack Compose (Material 3). It no longer wraps the web console — native Dashboard / Devices / Wi-Fi / Network / System screens talk directly to the router's goform APIs (`192.168.1.1` by default, auto-find on Wi-Fi), with the stock salted-MD5 login and AES-128-CBC `__enc` POST transport implemented natively. Live traffic graph, device block/unblock + speed limits, Wi-Fi/guest/WPS/schedule, WAN/port-forwarding/DMZ/UPnP/DDNS, LAN/DHCP/DNS (AdGuard-ready), admin password, config backup/restore, firmware flashing from the phone, syslog, reboot and factory reset — all native, animated, and honest about router errors. See [mobile-app/README.md](mobile-app/README.md) and [CHANGELOG.md](CHANGELOG.md).

### Native app screenshots

Rendered previews of the native Compose UI:

| Login | Dashboard | Devices | Wi-Fi | System | Themes |
|---|---|---|---|---|---|
| ![Login](docs/screenshots/app-login.png) | ![Dashboard](docs/screenshots/app-dashboard.png) | ![Devices](docs/screenshots/app-devices.png) | ![Wi-Fi](docs/screenshots/app-wifi.png) | ![System](docs/screenshots/app-system.png) | ![Themes](docs/screenshots/app-themes.png) |

## What's new in v1.3.0

- **Feature Hub on Overview:** searchable tiles for every router setting — WAN PPPoE/Static/DHCP, Wi-Fi/Guest/WPS/schedule/power, LAN/DHCP/DNS, static leases, clients + QoS, port forwarding/DMZ/UPnP/DDNS, MAC filter + ping block, parental/domain/time controls, admin password, time zone/clock, syslog, config backup/restore, firmware upgrade, reboot, and factory reset. Each tile jumps to the exact card. Ping test and NTP server settings are labelled unavailable (no firmware endpoint) instead of faked. See [CHANGELOG.md](CHANGELOG.md).

## What's new in v1.1.0

- **Fixed LAN / DHCP / DNS save** (`Operation failed (code )`): LAN settings now save via `goform/setSysTools` (matching how they are read) with an automatic `goform/setNAT` fallback on an empty/unconfirmed reply. Public DNS servers such as `94.140.14.14` / `94.140.15.15` can now be set for the whole home network.
- **Honest error reporting:** HTTP status is shown on failures, HTTP 401/403 returns to the login screen, and an empty router reply is reported as unconfirmed instead of fake success.
- **No silent LAN defaults:** if current LAN settings cannot be loaded, LAN save is disabled instead of overwriting them with guessed values.
- **Animated glass/neon UI:** aurora background, card entrance animation, glowing focus/hover states, responsive layout, and `prefers-reduced-motion` support — still zero external requests and within the 1 MiB flash budget.
- **Tests:** new LAN-save regression tests covering both endpoints, unknown-module empty replies, and HTTP 403.

> **Before flashing:** back up your current configuration (`.cfg`) first. Flashing can reset settings, and the router will reboot; Wi-Fi/LAN addresses may change, so reconnect and sign in again afterwards. Only flash on RTL8196E + RTL8192ER units running V12.01.01.xx firmware.

## Highlights

- **Fits Stock 1 MiB SPI Flash with 181 KiB Free Headroom:** Strips all `889.12 KiB` (68 files) of Tenda's stock multi-language ReasyUI frontend and replaces it in-place with a zero-dependency Pro Console + PWA + Setup Wizard, shrinking the flashable image from `905 KiB` to **`748.00 KiB` (`765,952` bytes)**.
- **Stealth Private Router Mode (Main Router Sees Only `"router"`):** Patches eCos `wandhcpc` (`0x00cfb0` + `0x00d384`) and `router_defaults["wan0_hostname"]` (`0x19bd6c`, `0x284ed0`) to report DHCP Option 12 Host Name **`"router"`** instead of `"Tenda"`. Combined with 1-click **Private WISP / Router NAT Mode**, your upstream main router **only ever displays one single device named `"router"`** — hiding all connected phones, laptops, and Ethernet PCs behind NAT (`192.168.2.1/24`).
- **Custom Local Console Domain (`http://customwifi.com/`):** Patches the 20-byte `.rodata` domain slot at `0x16f55c` so `http://customwifi.com/` and `http://www.customwifi.com/` resolve locally across Router (`dnsmasq`), IP-Forward (`ip_forward`), and Bridge (`bridge_input`) hooks.
- **Full Per-Device Bandwidth Control (Mbps QoS) + Wired & Wireless Visibility:** Live upload/download throughput per client, 1-click Mbps speed-limit presets (`1`–`50 Mbps`, `Unlimited`, or custom `KB/s`), inline device renaming, static DHCP IP reservations, and 1-click MAC block/unblock.
- **Hardened Zero-Dependency Pro Web UI:** Pure vanilla ES5 + CSS Grid/Flexbox (zero frameworks, zero external requests, zero `innerHTML`, zero `eval()`, strict CSP, ARIA accessible tabs & modals, salted MD5 + FIPS-197 AES-128-CBC `__enc=` encrypted POST transport, and automatic SHA-256 asset cache-busting).
- **Native Android Companion App (`CustomWiFi-TendaF6.apk`):** real Kotlin + Jetpack Compose app (no WebView) — native screens over the goform APIs with salted-MD5 login + AES `__enc` transport, plus auto-discovery via raw UDP IPv4 `A`-only DNS probing + 32-thread `/24` LAN scanning while strictly verifying `/manifest.json` so it never collides with an upstream stock Tenda main router.

---

## Target Hardware Specification (Silicon-Verified)

| Component | Verified Hardware Detail |
|---|---|
| **Router Model & PCB** | Tenda F6 (`PCB 10032374 V3.1`, `BOARD_NAME=F3_V2.0` / `F3_V3.0` compatible) |
| **SoC / CPU** | Realtek `RTL8196E` (Lexra MIPS-compatible core, 400 MHz, integrated 5-port 10/100 switch) |
| **2.4 GHz Wi-Fi Radio** | Realtek `RTL8192ER` (2×2 MIMO 802.11b/g/n N300, 4 external 5 dBi antennas) |
| **System Memory (RAM)** | ESMT `M12L64164A-5T` — **8 MiB SDRAM** |
| **Boot & OS Storage** | `H25S80` — **1 MiB (8 Mbit) SPI NOR Flash** |
| **Compatible Base Stock OS** | eCos 3.0 RTOS (`US_F3V3.0re_V12.01.01.63_multi_TDE01.bin` / `V12.01.01.43_multi`) |

> [!WARNING]
> **Hardware Revision Check:** Newer Tenda F6 **V4.0 / V5.0** boards use a different Wi-Fi/SoC chip (`RTL8192FE/Fn`, `V12.02.xx` firmware) and are **not** compatible with `RTL8192ER` (`V12.01.xx`) images. Only flash this firmware on `RTL8196E + RTL8192ER` units running `V12.01.01.xx` stock firmware!

---

## Architecture & Why eCos 3.0 (Not OpenWrt / Linux)

Realtek's smallest official `RTL8196E + RTL8192ER` Linux 2.6.30 SDK profile (`RTL8196E_92E_GW_16M`) requires **≥ 2 MiB flash** (`CONFIG_RTL_ROOT_IMAGE_OFFSET=0x100000` — the compressed Linux kernel and `rtl8192cd` WLAN driver alone consume 1,024 KiB before any root filesystem) and **≥ 16 MiB RAM**.

Instead of sacrificing Wi-Fi stability or requiring SMD flash/RAM soldering, **CustomWiFi Minimal OS** performs deterministic binary & ROMFS surgery on the stock eCos 3.0 firmware:

```mermaid
flowchart LR
  subgraph Flash["1 MiB SPI NOR Flash (H25S80)"]
    B["0x000000 - 0x007FFF\nBootloader + RF Cal\n32.00 KiB (Untouched)"]
    F["0x008000 - 0x0C2C01\nCustomWiFi Minimal OS (cs6c)\n747.00 KiB"]
    H["0x0C2C02 - 0x0EFFFF\nFree Flash Headroom\n181.00 KiB"]
    N["0x0F0000 - 0x0FFFFF\nNVRAM / ENVRAM Config\n64.00 KiB (Untouched)"]
  end
  B --> F --> H --> N
```

```mermaid
flowchart LR
  ISP["Main Router / ISP\n(e.g. 192.168.0.1)"] -- "Single DHCP Client\nHost Name: 'router'" --> F6["CustomWiFi Tenda F6\nPrivate NAT: 192.168.2.1\nhttp://customwifi.com/"]
  F6 -- "Hidden Behind NAT\n+ Mbps Speed Limits" --> C1["2.4 GHz Wi-Fi Clients"]
  F6 -- "Hidden Behind NAT\n+ Mbps Speed Limits" --> C2["Wired Ethernet PCs"]
  F6 -- "Isolated VAP" --> C3["Guest Wi-Fi SSID"]
```

### Binary & Container Engineering Details

1. **Outer `RTK0` & Inner `cs6c` Integrity:** Recomputes the exact 16-bit big-endian two's-complement `cs6c` body checksum (`sum == 0x0000`), pads to 4 KiB SPI erase-sector alignment, and writes the outer `RTK0` bitwise-inverted CRC-32 (`~crc32(raw[0x0c:]) & 0xFFFFFFFF`).
2. **MIPS LZMA Decompressor Stub Relocation:** Relocates all **43 symbol-dependent 32-bit MIPS instructions** (41 `BSS + offset` words including 4 branch-delay-slot `lui` pairs, plus 2 `LZMA_END` words) inside the 10,248-byte bootloader stub — proven with **0 byte diffs** in bidirectional cross-build tests (`test_03`).
3. **Realtek `LzmaDecode` Header Contract:** Emits exact 32-bit little-endian `outSize` (`2,809,720` B) with `outSizeHigh == 0` (`props=0x5d`, 8 MiB dictionary), avoiding Realtek `rtkload`'s fatal `Too big uncompressed stream` halt on streamed `0xFFFFFFFFFFFFFFFF` headers.
4. **GoAhead `websRomPageIndex` In-Place Replacement:** Zero-fills the old 68-entry ROMFS table (`0x1a61cc..0x1a660c`) and 910,462-byte ROMFS data pool (`0x1a661c..0x284a9a`), packs our 15-file custom UI with 4-byte alignment, and asserts byte-for-byte invariance of the eCos kernel, TCP/IP stack, Hardware NAT, and `rtl8192cd` radio driver (`test_04`).
5. **GoAhead Epoch-1970 Cache Defeat:** GoAhead serves static ROMFS files with `Last-modified: Thu Jan 01 00:00:00 1970` and no `Cache-Control`, causing desktop browsers to cache old CSS/JS for years under RFC 9111 heuristic freshness. `build_minimal_os.py` injects deterministic 8-hex SHA-256 query hashes (`style.css?v=...`, `app.js?v=...`, `crypto.js?v=...`) on every build.

---

## Complete Feature Matrix

| Category | Supported Features in CustomWiFi Minimal OS |
|---|---|
| **Operating Modes** | **Private Wireless Router (WISP)**, **Standard WAN Router**, **Universal Repeater**, **Access Point (AP)** |
| **Stealth Upstream Identity** | Reports DHCP Option 12 Host Name **`"router"`** to upstream router; hides all downstream wired & Wi-Fi device names behind NAT in WISP/Router modes |
| **WAN Uplink Types** | **Dynamic IP (DHCP)**, **PPPoE**, **Static IP**, **WISP Wireless WAN**, auto MTU (`1500` / `1492`), MAC Clone (Factory / Connected PC / Custom MAC) |
| **Devices & Bandwidth QoS** | Wired Ethernet + 2.4 GHz Wi-Fi client tracking, live Down/Up throughput, **Mbps speed-limit presets** (`1`–`50 Mbps`, `Unlimited`, custom `KB/s`), inline device rename, CSV export, 1-click Block/Unblock, Static DHCP IP Reservations |
| **2.4 GHz Wireless & Guest** | `WPA2-PSK (AES)`, `WPA/WPA2-PSK Mixed (TKIP+AES)`, `WPA-PSK`, `Open`; Hide SSID toggle; AP Client Isolation; 802.11b/g/n modes; Channels 1–13; `20`/`40`/`Auto` MHz width; High/Medium/Low TX power; WPS + Push-Button; Quiet-Hours Radio Schedule; **Guest Wi-Fi Network (VAP)** |
| **NAT & Port Forwarding** | Virtual Servers / Port Forwarding with 1-click presets (**HTTP 80**, **HTTPS 443**, **FTP 21**, **FTP Private Port 2121→21**, **SSH 22**, **DNS 53**, **RDP 3389**), **UPnP**, **DMZ Host**, **Dynamic DNS** (`No-IP`, `DynDNS`, `3322`, `88IP`) |
| **Firewall & Access Control** | Block WAN ICMP Ping; **Interactive Wireless/LAN MAC Filter** (Blacklist & Whitelist, 1-click import online devices, local console lockout guard); **Time-Based Access Control** (hours + Mon–Sun day selector per device); **Domain Filtering** (up to 32 blocked/allowed domain keywords) |
| **System & Setup Wizard** | Guided **Quick Setup Wizard** (`/quickset.html`), Private LAN subnet & DHCP server config, Salted-MD5 + AES-128-CBC admin auth, Remote WAN Web forced OFF, Time Zone & Nightly Idle Auto-Maintenance, Live Syslog viewer & `.log` download, Config Backup/Restore (`.cfg`), Firmware Upgrade with countdown & readiness check, Reboot & Factory Reset |

---

## Companion Android App (`mobile-app/`)

`CustomWiFi-TendaF6.apk` (`com.customwifi.tendaf6`, Android 7.0+ `minSdk 24` / `targetSdk 34`) provides a dedicated mobile controller built for multi-router home setups:

- **Zero False-Positives Against Stock Main Routers:** Strictly validates `GET /manifest.json` (`HTTP 200` JSON containing `"CustomWiFi"` / `"Tenda F6"`). If your upstream main router at `192.168.0.1` is *also* a stock Tenda router (which returns `HTTP 302` on `/manifest.json`), it is 100% rejected.
- **Instant Raw UDP IPv4 `A`-Only DNS Probing:** Sends a 32-byte IPv4 `A` query for `customwifi.com` directly over the Wi-Fi socket, bypassing Android's 5-second IPv6 `AAAA` timeout (eCos `bridge_input` drops `AAAA`) and Android Private DNS (DNS-over-TLS).
- **32-Thread `/24` LAN Discovery:** Automatically locates your Tenda F6 even if it is running in Repeater mode on a dynamic DHCP IP (e.g., `192.168.0.109`) while your phone is associated with the main router's Wi-Fi AP.
- **Native Compose Screens (v2.0.0):** Dashboard with live traffic graph, Devices with search/block/speed limits, Wi-Fi + guest + WPS + schedule, Network (WAN, port forwarding, DMZ/UPnP, DDNS), and System (LAN/DHCP/DNS, admin password, backup/restore, firmware flash, syslog, reboot/reset). No WebView anywhere.
- **Native File Picker & Exports:** Supports `.bin` firmware flashing, `RouterCfm.cfg` config restore/backup, and `RouterSystem.log` viewing from the phone.

---

## Repository Structure

```text
├── build/
│   ├── build_minimal_os.py     # Zero-dependency Python 3 firmware dissector, patcher & packer
│   ├── build.sh                # Reproducible CLI build wrapper
│   └── Dockerfile              # Containerized build environment
├── overlay/www/
│   ├── index.html              # Desktop Sidebar + 2-Column Bento & Mobile Pro Console
│   ├── style.css               # Responsive dark glass/bento theme (zero external fonts/icons)
│   ├── app.js                  # Vanilla ES5 controller (strict textContent-only DOM, XHR)
│   ├── crypto.js               # Pure-JS UTF-8 Base64, RFC 1321 MD5 & FIPS-197 AES-128-CBC
│   ├── login.html              # Salted MD5 + AES-128-CBC login screen
│   ├── quickset.html           # Guided Setup Wizard (Router / WISP / Repeater / AP)
│   ├── sw.js                   # Cache-first app-shell Service Worker
│   ├── manifest.json           # Standalone PWA manifest + 192/512 PNG icons
│   └── *.html / *.asp          # Required GoAhead C-redirect compatibility stubs
├── mobile-app/                 # Native Kotlin Android companion app (Gradle 8.7 / SDK 34)
├── tests/
│   ├── test_firmware_build.py  # 12 automated binary invariance, security, crypto & API tests
│   └── mock_ecos_server.py     # Local offline eCos GoAhead simulator for UI development
├── out/
│   ├── tenda-f6-minimal-os.bin # Flashable Web UI firmware image (748.00 KiB)
│   ├── CustomWiFi-TendaF6.apk  # Signed companion Android APK (5.40 MB)
│   ├── SIZE_REPORT.md          # Exact byte-level flash budget report
│   └── VERIFIED_vs_UNVERIFIED.md # Hardware & binary disassembly audit log
├── FLASHING.md                 # Pre-flight safety, SPI backup, Web flash & TFTP recovery guide
├── TEST_PLAN.md                # Offline & live hardware verification checklist
└── LICENSE                     # MIT License
```

---

## Quick Start

### Option A — Flash Prebuilt Release (`out/`)

1. Verify SHA-256 checksums before flashing:
   - `out/tenda-f6-minimal-os.bin` (`765,952` B):  
     `29b238376e71172a48ff4dd87c261e579510fb17c3e37980e890924a4ef0947e`
   - `out/CustomWiFi-TendaF6.apk` (`5,658,975` B):  
     `248a93ccf353ab5ab48b5ad7a5f51855cbd53e30369c36dedf2fb55e9a377c27`
2. Connect to your Tenda F6 (`V12.01.01.xx`), open **System → Firmware Upgrade**, upload `out/tenda-f6-minimal-os.bin`, and wait ~60 seconds.
3. Open `http://customwifi.com/` (or install `out/CustomWiFi-TendaF6.apk` on Android).
4. If connecting wirelessly to a main router, click **Hide Devices as "router" (Enable WISP)** in the top banner — your F6 will reboot onto private subnet `192.168.2.1` (`http://customwifi.com/`) while appearing on your main router as a single device named **`"router"`**.

### Option B — Build Firmware from Official Stock Image or 1 MiB SPI Dump

Place Tenda's official `US_F3V3.0re_V12.01.01.63_multi_TDE01.bin` (or your own `flashrom` 1 MiB SPI backup) in `stock_fw/`, then run:

```bash
python3 build/build_minimal_os.py \
  --input stock_fw/US_F3V3.0re_V12.01.01.63_multi_TDE01.bin \
  --overlay overlay/www \
  --output out/tenda-f6-minimal-os.bin \
  --tftp-output out/tenda-f6-minimal-os-tftp-cs6c.bin \
  --size-report out/SIZE_REPORT.md \
  --reproduce-stock
```

### Run Automated Verification & Local Mock Router Server

```bash
# Run all 12 firmware, crypto, security, and ROMFS tests
python3 -m unittest discover -s tests -v

# Preview the embedded ROMFS UI locally against a mock eCos backend on port 8088
python3 tests/mock_ecos_server.py out/tenda-f6-minimal-os.bin 8088
```

### Build the Companion Android APK

```bash
cd mobile-app
gradle testDebugUnitTest assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk
```
*(A ready-to-use GitHub Actions workflow template is also included in `ci/build-android-apk.yml`.)*

---

## Safety & Credits

- Read [FLASHING.md](FLASHING.md) before performing low-level SPI or bootloader TFTP operations. Never erase `0x000000..0x007FFF` (bootloader + unique factory Wi-Fi RF calibration).
- **Author:** Created by **Ruhul Amin Bokshi** ([LICENSE](LICENSE) — MIT).
