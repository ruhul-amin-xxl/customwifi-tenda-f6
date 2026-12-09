# Test Plan — Tenda F6 Minimal OS

> Created by **Ruhul Amin Bokshi**

---

## Part A — Automated Offline Tests (Already Executed & Passing)

Run locally via `python -m unittest discover -s tests -v`:

| # | Test | Result |
|---|---|---|
| 1 | Output `.bin` exists and matches `.sha256` digest | **PASS** |
| 2 | `RTK0` inverted-CRC32, 4 KiB alignment, `cs6c` `burnAddr=0x8000` / `startAddr=0x80500000`, 16-bit BE checksum `== 0x0000`, burn end `<= 0x0F0000` | **PASS** (`724.00 KiB`, 206 KiB headroom) |
| 3 | Bidirectional MIPS LZMA stub relocation (`F3V3.0re` ↔ `F6V5.0re`, all 10,248 bytes) | **PASS** (0 byte diffs) |
| 4 | eCos kernel/driver/data/BSS invariance outside `websRomPageIndex` & ROMFS region | **PASS** (0 bytes altered) |
| 5 | All 11 ROMFS entries, C-level redirect pages (`/login.html`, `/quickset.html`, etc.), footer credit, resolved AES flag | **PASS** |
| 6 | Static security scan: zero `innerHTML` and zero `eval()` across `/overlay/www` | **PASS** |
| 7 | Synthetic 1 MiB SPI dump input reproduces byte-identical flashable image | **PASS** |
| 8 | Hard partition ceiling guard aborts if image exceeds budget | **PASS** |
| 9 | Node.js live execution of `overlay/www/crypto.js` (UTF-8 Base64, RFC-1321 MD5, FIPS-197 AES-128-CBC + PKCS7 + KDF XOR) decrypted by pure-Python backend | **PASS** |
| 10 | End-to-end mock eCos HTTP server serving extracted ROMFS directly from `out/tenda-f6-minimal-os.bin` | **PASS** |

---

## Part B — Mandatory Physical Hardware Bench Tests (Must Run on Router)

Execute in order after taking your verified 1 MiB SPI backup (`FLASHING.md`):

| # | Category | Test Procedure | Pass Criteria |
|---|---|---|---|
| H1 | **Boot & UART** | Power on with `38400 8N1` UART attached; record JEDEC ID, RAM size, `Envram`/`Nvram` base addresses | Decompresses without `LZMA: Decoding error`, boots to `192.168.0.1`, all 6 LEDs (`SYS`, `WIFI`, `WAN`, `LAN1-3`) behave properly |
| H2 | **Auth & Lockout** | Set admin password via `/quickset.html` or `LAN & System`; test wrong password (verify error & attempt counter), correct login, logout, and unauthenticated direct request to `/goform/getStatus` | Login succeeds via `/login/Auth` (`ecos_pw` cookie), unauthenticated API returns login redirect, remote WAN management remains unreachable from WAN IP |
| H3 | **XSS Defense** | Connect a client with DHCP hostname `<img src=x onerror=alert(1)>` and open **Devices** tab | Literal string displayed safely via `textContent`; zero JS execution |
| H4 | **WAN DHCP & MAC Clone** | Connect WAN to upstream DHCP router; verify IP/mask/gateway (`statusWanGaterway`)/DNS/internet; test **Clone Connected PC** MAC | WAN IP & Internet OK; upstream sees cloned MAC |
| H5 | **WAN Static** | Configure static IP, mask, gateway, manual DNS (`1.1.1.1` / `8.8.8.8`) | Internet reachable; DNS resolves via configured servers |
| H6 | **WAN PPPoE** | Configure PPPoE credentials + `MTU = 1492`; test HTTPS sites requiring path MTU clamping | PPPoE dials up cleanly; large HTTPS/TLS payloads transfer without stalls |
| H7 | **LAN & DHCP** | Change DHCP pool range & DNS; connect wired + wireless clients | Clients receive leases in new pool & resolve DNS; invalid subnet/IP rejected in UI |
| H8 | **Main Wi-Fi (`RTL8192ER`)** | Configure WPA2-PSK SSID, channel, 20/40 MHz width, TX power; measure throughput (`iperf3`) | Stable 2.4 GHz N300 association; verify hardware NAT / fastpath baseline speed |
| H9 | **Guest / Second SSID (`wlan0-va0`)** | Enable Second SSID (`wifiVirSsid`) with separate SSID & password; connect phone | Second SSID broadcasts and passes internet traffic *(document whether stock eCos enforces L2/LAN isolation on `wlan0-va0`)* |
| H10 | **Repeater Mode (`client+ap`)** | Switch to Universal Repeater, scan nearby Wi-Fi, connect to upstream AP | Router reboots, bridges to upstream via `wlan0-vxd0`, clients get upstream DHCP with no double-NAT |
| H11 | **Devices & Live Counters** | Stream traffic on 2 devices; observe **Status** & **Devices** live rates; test **Block** and **Unblock** | Live KB/s–MB/s updates every 3–5 s; blocked client loses internet and recovers on Unblock |
| H12 | **Reboot Persistence** | Change SSID, WAN mode, LAN DHCP range, and admin password; hard power-cycle (unplug 9V for 10 s) | All settings persist in flash NVRAM after cold boot |
| H13 | **Web UI Recovery / Upgrade** | Upload stock or rebuilt `.bin` through `LAN & System → Flash Firmware` | Cleanly upgrades and reboots |
| H14 | **24-Hour Soak Test** | Run continuous mixed LAN+Wi-Fi traffic (periodic ping + web/video load) for 24 hours with UART log capture | Zero crashes, zero watchdog/OOM reboots, steady latency/throughput, responsive web UI after 24 h |
