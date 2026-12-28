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

- **Base stock binary**: `US_F3V3.0re_V12.01.01.63_multi_TDE01.bin`
- **Output image**: `tenda-f6-minimal-os-v2.3.1-mobilenav.bin`
- **Output SHA-256**: `afebaddd23ddbf48f6f4845a37b3979e4b96ac2a2958f2ba4d77cee6a5df2538`

| Metric | Stock Firmware | Minimal OS | Delta |
|---|---:|---:|---:|
| Flashable `.bin` (`RTK0` padded to 4 KiB sector) | 905,216 B (884.00 KiB) | 770,048 B (752.00 KiB) | **-135,168 B (132.00 KiB saved)** |
| Burned `cs6c` payload (`burnAddr=0x8000`) | 903,170 B (882.00 KiB) | 765,954 B (748.00 KiB) | **-137,216 B (134.00 KiB saved)** |
| MIPS LZMA decompressor stub | 10,248 B | 10,248 B | 0 B (relocated) |
| LZMA compressed eCos + UI stream | 892,674 B (871.75 KiB) | 755,265 B (737.56 KiB) | **-137,409 B** |
| Embedded Web UI (uncompressed ROMFS) | 910,296 B (888.96 KiB, 68 files) | 185,643 B (181.29 KiB, 14 files) | **-724,653 B (-79.6%)** |
| eCos 3.0 kernel + TCP/IP + `rtl8192cd` (8192ER) + GoAhead (uncompressed) | 1,899,258 B (1854.74 KiB) | 1,899,258 B (1854.74 KiB) | 0 B (byte-for-byte invariant) |

## 3. Stock Web UI Breakdown Removed

| Stock Directory | Uncompressed Size |
|---|---:|
| `lang` | 414,001 B (404.30 KiB) |
| `js` | 298,161 B (291.17 KiB) |
| `css` | 78,919 B (77.07 KiB) |
| `(root html/ico)` | 77,327 B (75.51 KiB) |
| `fonts` | 29,084 B (28.40 KiB) |
| `img` | 12,804 B (12.50 KiB) |

## 4. Minimal OS Custom Web UI (`/overlay/www`) Breakdown

| Web Path | Uncompressed Size | ROMFS Offset |
|---|---:|---|
| `/app.js` | 83,462 B (81.51 KiB) | `0x1A66F0` |
| `/crypto.js` | 7,335 B (7.16 KiB) | `0x1BACF8` |
| `/favicon.ico` | 198 B (0.19 KiB) | `0x1BC9A0` |
| `/icon.png` | 813 B (0.79 KiB) | `0x1BCA68` |
| `/index.html` | 51,842 B (50.63 KiB) | `0x1BCD98` |
| `/login.html` | 5,169 B (5.05 KiB) | `0x1C981C` |
| `/loginerror.html` | 112 B (0.11 KiB) | `0x1CAC50` |
| `/loginsuccess.html` | 110 B (0.11 KiB) | `0x1CACC4` |
| `/manifest.json` | 390 B (0.38 KiB) | `0x1CAD34` |
| `/network-diagnose.html` | 110 B (0.11 KiB) | `0x1CAEBC` |
| `/quickset.html` | 12,735 B (12.44 KiB) | `0x1CAF2C` |
| `/redirect_set_wlsec.asp` | 113 B (0.11 KiB) | `0x1CE0EC` |
| `/style.css` | 22,129 B (21.61 KiB) | `0x1CE160` |
| `/sw.js` | 1,125 B (1.10 KiB) | `0x1D37D4` |
| **Total Minimal UI (14 files)** | **185,643 B (181.29 KiB)** | — |

## 5. Why Linux Could Not Fit (Reference Ceiling)

- Realtek's smallest official `RTL8196E + RTL8192ER` Linux 2.6.30 SDK config (`AskeyDB40/RTL8197_3411D_2`, `boards/rtl8196e/config.linux-2.6.30.RTL8196E_92E_GW_16M`) sets `CONFIG_RTL_FLASH_SIZE=0x200000` (2 MiB) and `CONFIG_RTL_ROOT_IMAGE_OFFSET=0x100000` (1 MiB) — meaning the compressed Linux kernel + `rtl8192cd` driver alone fills 1 MiB with 0 bytes left for rootfs, and requires ≥16 MiB RAM.
- By keeping the verified eCos 3.0 RTOS + `rtl8192cd` (RTL8192ER) + Hardware NAT core and replacing 100% of Tenda's bloated ReasyUI frontend in-place, this firmware fits comfortably inside the stock 1 MiB flash (`H25S80`) and 8 MiB SDRAM (`M12L64164A-5T`) with zero hardware modifications.
