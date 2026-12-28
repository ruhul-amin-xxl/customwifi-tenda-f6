# Size Report — Tenda F6 Minimal OS (1 MiB SPI Flash / 8 MiB SDRAM)

> Created by **Ruhul Amin Bokshi**

## 1. Flash Partition Budget (H25S80 — 1,048,576 bytes / 1,024.00 KiB)

| Region | Offset Range | Size | Status |
|---|---|---:|---|
| Realtek Bootcode + HW RF Calibration (`HW_WLAN0_*`) | `0x000000` – `0x007FFF` | 32.00 KiB (32,768 B) | Preserved untouched |
| **Minimal OS Firmware (`cs6c` burn region)** | `0x008000` – `0x0C2C01` | **747.00 KiB (764,930 B)** | **FITS (within 928 KiB safety ceiling)** |
| Free flash margin before top 64 KiB NVRAM ceiling (`0x0F0000`) | `0x0C2C02` – `0x0EFFFF` | **181.00 KiB (185,342 B)** | Headroom |
| Top 64 KiB Reserved (`nvram` / `envram` / `snvram` config) | `0x0F0000` – `0x0FFFFF` | 64.00 KiB (65,536 B) | Preserved untouched |

## 2. Stock vs. Minimal OS Comparison

- **Base stock binary**: `tenda-f6-minimal-os-v1.7.0.bin`
- **Output image**: `tenda-f6-minimal-os-v1.8.0.bin`
- **Output SHA-256**: `1d4f151225be5bbbdcbd7d4b1ce69aace9b38025b411b012a0d4e99217a16dcb`

| Metric | Stock Firmware | Minimal OS | Delta |
|---|---:|---:|---:|
| Flashable `.bin` (`RTK0` padded to 4 KiB sector) | 770,048 B (752.00 KiB) | 765,952 B (748.00 KiB) | **-4,096 B (4.00 KiB saved)** |
| Burned `cs6c` payload (`burnAddr=0x8000`) | 765,954 B (748.00 KiB) | 764,930 B (747.00 KiB) | **-1,024 B (1.00 KiB saved)** |
| MIPS LZMA decompressor stub | 10,248 B | 10,248 B | 0 B (relocated) |
| LZMA compressed eCos + UI stream | 755,511 B (737.80 KiB) | 753,871 B (736.20 KiB) | **-1,640 B** |
| Embedded Web UI (uncompressed ROMFS) | 190,240 B (185.78 KiB, 15 files) | 179,975 B (175.76 KiB, 14 files) | **-10,265 B (-5.4%)** |
| eCos 3.0 kernel + TCP/IP + `rtl8192cd` (8192ER) + GoAhead (uncompressed) | 2,619,444 B (2558.05 KiB) | 2,619,444 B (2558.05 KiB) | 0 B (byte-for-byte invariant) |

## 3. Stock Web UI Breakdown Removed

| Stock Directory | Uncompressed Size |
|---|---:|
| `(root html/ico)` | 190,240 B (185.78 KiB) |

## 4. Minimal OS Custom Web UI (`/overlay/www`) Breakdown

| Web Path | Uncompressed Size | ROMFS Offset |
|---|---:|---|
| `/app.js` | 79,361 B (77.50 KiB) | `0x1A6A80` |
| `/crypto.js` | 7,335 B (7.16 KiB) | `0x1BA084` |
| `/favicon.ico` | 198 B (0.19 KiB) | `0x1BBD2C` |
| `/icon.png` | 813 B (0.79 KiB) | `0x1BBDF4` |
| `/index.html` | 48,627 B (47.49 KiB) | `0x1BC124` |
| `/login.html` | 5,169 B (5.05 KiB) | `0x1C7F18` |
| `/loginerror.html` | 112 B (0.11 KiB) | `0x1C934C` |
| `/loginsuccess.html` | 110 B (0.11 KiB) | `0x1C93C0` |
| `/manifest.json` | 390 B (0.38 KiB) | `0x1C9430` |
| `/network-diagnose.html` | 110 B (0.11 KiB) | `0x1C95B8` |
| `/quickset.html` | 12,735 B (12.44 KiB) | `0x1C9628` |
| `/redirect_set_wlsec.asp` | 113 B (0.11 KiB) | `0x1CC7E8` |
| `/style.css` | 23,777 B (23.22 KiB) | `0x1CC85C` |
| `/sw.js` | 1,125 B (1.10 KiB) | `0x1D2540` |
| **Total Minimal UI (14 files)** | **179,975 B (175.76 KiB)** | — |

## 5. Why Linux Could Not Fit (Reference Ceiling)

- Realtek's smallest official `RTL8196E + RTL8192ER` Linux 2.6.30 SDK config (`AskeyDB40/RTL8197_3411D_2`, `boards/rtl8196e/config.linux-2.6.30.RTL8196E_92E_GW_16M`) sets `CONFIG_RTL_FLASH_SIZE=0x200000` (2 MiB) and `CONFIG_RTL_ROOT_IMAGE_OFFSET=0x100000` (1 MiB) — meaning the compressed Linux kernel + `rtl8192cd` driver alone fills 1 MiB with 0 bytes left for rootfs, and requires ≥16 MiB RAM.
- By keeping the verified eCos 3.0 RTOS + `rtl8192cd` (RTL8192ER) + Hardware NAT core and replacing 100% of Tenda's bloated ReasyUI frontend in-place, this firmware fits comfortably inside the stock 1 MiB flash (`H25S80`) and 8 MiB SDRAM (`M12L64164A-5T`) with zero hardware modifications.
