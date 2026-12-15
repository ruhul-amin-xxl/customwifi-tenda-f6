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

- **Base stock binary**: `tenda-f6-minimal-os-v1.1.0.bin`
- **Output image**: `tenda-f6-minimal-os-v1.2.0.bin`
- **Output SHA-256**: `c49df5992ad4868f7a42bb579e8e6f25774e41b87194a2498764abbc05c4cc40`

| Metric | Stock Firmware | Minimal OS | Delta |
|---|---:|---:|---:|
| Flashable `.bin` (`RTK0` padded to 4 KiB sector) | 765,952 B (748.00 KiB) | 765,952 B (748.00 KiB) | **-0 B (0.00 KiB saved)** |
| Burned `cs6c` payload (`burnAddr=0x8000`) | 764,930 B (747.00 KiB) | 764,930 B (747.00 KiB) | **-0 B (0.00 KiB saved)** |
| MIPS LZMA decompressor stub | 10,248 B | 10,248 B | 0 B (relocated) |
| LZMA compressed eCos + UI stream | 754,618 B (736.93 KiB) | 754,380 B (736.70 KiB) | **-238 B** |
| Embedded Web UI (uncompressed ROMFS) | 197,735 B (193.10 KiB, 15 files) | 195,669 B (191.08 KiB, 15 files) | **-2,066 B (-1.0%)** |
| eCos 3.0 kernel + TCP/IP + `rtl8192cd` (8192ER) + GoAhead (uncompressed) | 2,611,956 B (2550.74 KiB) | 2,611,956 B (2550.74 KiB) | 0 B (byte-for-byte invariant) |

## 3. Stock Web UI Breakdown Removed

| Stock Directory | Uncompressed Size |
|---|---:|
| `(root html/ico)` | 197,735 B (193.10 KiB) |

## 4. Minimal OS Custom Web UI (`/overlay/www`) Breakdown

| Web Path | Uncompressed Size | ROMFS Offset |
|---|---:|---|
| `/app.js` | 85,569 B (83.56 KiB) | `0x1A68C8` |
| `/crypto.js` | 8,183 B (7.99 KiB) | `0x1BB70C` |
| `/favicon.ico` | 198 B (0.19 KiB) | `0x1BD704` |
| `/icon-512.png` | 2,590 B (2.53 KiB) | `0x1BD7CC` |
| `/icon.png` | 813 B (0.79 KiB) | `0x1BE1EC` |
| `/index.html` | 61,035 B (59.60 KiB) | `0x1BE51C` |
| `/login.html` | 4,762 B (4.65 KiB) | `0x1CD388` |
| `/loginerror.html` | 112 B (0.11 KiB) | `0x1CE624` |
| `/loginsuccess.html` | 110 B (0.11 KiB) | `0x1CE698` |
| `/manifest.json` | 476 B (0.46 KiB) | `0x1CE708` |
| `/network-diagnose.html` | 110 B (0.11 KiB) | `0x1CE8E8` |
| `/quickset.html` | 12,776 B (12.48 KiB) | `0x1CE958` |
| `/redirect_set_wlsec.asp` | 113 B (0.11 KiB) | `0x1D1B44` |
| `/style.css` | 17,677 B (17.26 KiB) | `0x1D1BB8` |
| `/sw.js` | 1,145 B (1.12 KiB) | `0x1D60C8` |
| **Total Minimal UI (15 files)** | **195,669 B (191.08 KiB)** | — |

## 5. Why Linux Could Not Fit (Reference Ceiling)

- Realtek's smallest official `RTL8196E + RTL8192ER` Linux 2.6.30 SDK config (`AskeyDB40/RTL8197_3411D_2`, `boards/rtl8196e/config.linux-2.6.30.RTL8196E_92E_GW_16M`) sets `CONFIG_RTL_FLASH_SIZE=0x200000` (2 MiB) and `CONFIG_RTL_ROOT_IMAGE_OFFSET=0x100000` (1 MiB) — meaning the compressed Linux kernel + `rtl8192cd` driver alone fills 1 MiB with 0 bytes left for rootfs, and requires ≥16 MiB RAM.
- By keeping the verified eCos 3.0 RTOS + `rtl8192cd` (RTL8192ER) + Hardware NAT core and replacing 100% of Tenda's bloated ReasyUI frontend in-place, this firmware fits comfortably inside the stock 1 MiB flash (`H25S80`) and 8 MiB SDRAM (`M12L64164A-5T`) with zero hardware modifications.
