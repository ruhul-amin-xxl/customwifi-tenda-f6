# Size Report — Tenda F6 Minimal OS (1 MiB SPI Flash / 8 MiB SDRAM)

> Created by **Ruhul Amin Bokshi**

## 1. Flash Partition Budget (H25S80 — 1,048,576 bytes / 1,024.00 KiB)

| Region | Offset Range | Size | Status |
|---|---|---:|---|
| Realtek Bootcode + HW RF Calibration (`HW_WLAN0_*`) | `0x000000` – `0x007FFF` | 32.00 KiB (32,768 B) | Preserved untouched |
| **Minimal OS Firmware (`cs6c` burn region)** | `0x008000` – `0x0C3001` | **748.00 KiB (765,954 B)** | **FITS (within 928 KiB safety ceiling)** |
| Free flash margin before top 64 KiB NVRAM ceiling (`0x0F0000`) | `0x0C3002` – `0x0EFFFF` | **180.00 KiB (184,318 B)** | Headroom |
| Top 64 KiB Reserved (`nvram` / `envram` / `snvram` config) | `0x0F0000` – `0x0FFFFF` | 64.00 KiB (65,536 B) | Preserved untouched |

## 2. Stock vs. Minimal OS Comparison

- **Base stock binary**: `tenda-f6-minimal-os-v1.3.0.bin`
- **Output image**: `tenda-f6-minimal-os-v1.4.0.bin`
- **Output SHA-256**: `7e2d51a2c2d09b4ee809cd9b7b791cfbacdd7e47aa0877fd7fc38f17962c4f4d`

| Metric | Stock Firmware | Minimal OS | Delta |
|---|---:|---:|---:|
| Flashable `.bin` (`RTK0` padded to 4 KiB sector) | 770,048 B (752.00 KiB) | 770,048 B (752.00 KiB) | **-0 B (0.00 KiB saved)** |
| Burned `cs6c` payload (`burnAddr=0x8000`) | 765,954 B (748.00 KiB) | 765,954 B (748.00 KiB) | **-0 B (0.00 KiB saved)** |
| MIPS LZMA decompressor stub | 10,248 B | 10,248 B | 0 B (relocated) |
| LZMA compressed eCos + UI stream | 754,821 B (737.13 KiB) | 755,376 B (737.67 KiB) | **--555 B** |
| Embedded Web UI (uncompressed ROMFS) | 194,543 B (189.98 KiB, 15 files) | 185,923 B (181.57 KiB, 15 files) | **-8,620 B (-4.4%)** |
| eCos 3.0 kernel + TCP/IP + `rtl8192cd` (8192ER) + GoAhead (uncompressed) | 2,615,144 B (2553.85 KiB) | 2,615,144 B (2553.85 KiB) | 0 B (byte-for-byte invariant) |

## 3. Stock Web UI Breakdown Removed

| Stock Directory | Uncompressed Size |
|---|---:|
| `(root html/ico)` | 194,543 B (189.98 KiB) |

## 4. Minimal OS Custom Web UI (`/overlay/www`) Breakdown

| Web Path | Uncompressed Size | ROMFS Offset |
|---|---:|---|
| `/app.js` | 89,746 B (87.64 KiB) | `0x1A6A90` |
| `/crypto.js` | 8,183 B (7.99 KiB) | `0x1BC924` |
| `/favicon.ico` | 198 B (0.19 KiB) | `0x1BE91C` |
| `/icon-512.png` | 2,590 B (2.53 KiB) | `0x1BE9E4` |
| `/icon.png` | 813 B (0.79 KiB) | `0x1BF404` |
| `/index.html` | 46,998 B (45.90 KiB) | `0x1BF734` |
| `/login.html` | 5,169 B (5.05 KiB) | `0x1CAECC` |
| `/loginerror.html` | 112 B (0.11 KiB) | `0x1CC300` |
| `/loginsuccess.html` | 110 B (0.11 KiB) | `0x1CC374` |
| `/manifest.json` | 476 B (0.46 KiB) | `0x1CC3E4` |
| `/network-diagnose.html` | 110 B (0.11 KiB) | `0x1CC5C4` |
| `/quickset.html` | 10,852 B (10.60 KiB) | `0x1CC634` |
| `/redirect_set_wlsec.asp` | 113 B (0.11 KiB) | `0x1CF09C` |
| `/style.css` | 19,309 B (18.86 KiB) | `0x1CF110` |
| `/sw.js` | 1,144 B (1.12 KiB) | `0x1D3C80` |
| **Total Minimal UI (15 files)** | **185,923 B (181.57 KiB)** | — |

## 5. Why Linux Could Not Fit (Reference Ceiling)

- Realtek's smallest official `RTL8196E + RTL8192ER` Linux 2.6.30 SDK config (`AskeyDB40/RTL8197_3411D_2`, `boards/rtl8196e/config.linux-2.6.30.RTL8196E_92E_GW_16M`) sets `CONFIG_RTL_FLASH_SIZE=0x200000` (2 MiB) and `CONFIG_RTL_ROOT_IMAGE_OFFSET=0x100000` (1 MiB) — meaning the compressed Linux kernel + `rtl8192cd` driver alone fills 1 MiB with 0 bytes left for rootfs, and requires ≥16 MiB RAM.
- By keeping the verified eCos 3.0 RTOS + `rtl8192cd` (RTL8192ER) + Hardware NAT core and replacing 100% of Tenda's bloated ReasyUI frontend in-place, this firmware fits comfortably inside the stock 1 MiB flash (`H25S80`) and 8 MiB SDRAM (`M12L64164A-5T`) with zero hardware modifications.
