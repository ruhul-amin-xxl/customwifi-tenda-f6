# Flashing & Recovery Guide — Tenda F6 Minimal OS (PCB 10032374 V3.1)

> Created by **Ruhul Amin Bokshi**
>
> **STOP AND READ FIRST:** Never write to SPI flash without a verified 1 MiB backup of `U503` (`H25S80`). Your router's unique Wi-Fi RF calibration (`HW_WLAN0_*`), factory MAC (`D8:32:14:XX:XX:XX`), and bootloader live in `0x000000..0x007FFF`. Losing those sectors permanently degrades Wi-Fi or bricks the board.

---

## Step 1 — Pre-Flight Multimeter & Hardware Safety Checks

1. **Check `U503` (`H25S80`) Flash Voltage (CRITICAL):**
   - Power the router normally (`9V DC`).
   - Measure DC voltage between **`U503` pin 8 (VCC)** (top-right pin opposite pin-1 dot) and **GND** (`J3` pin 4 or DC jack outer barrel).
   - **Expected:** `~3.3 V` (matching Realtek RTL8196E SPI and Tenda's SPI flash table).
   - **If you read `~1.8 V`:** You **MUST** use a 1.8 V level-shifter adapter on your SPI programmer (CH341A/FT2232H/Raspberry Pi) — applying 3.3 V to a 1.8 V flash chip will destroy it.
2. **Identify `J3` UART Pinout (4-pin header next to `U1` RTL8196E):**
   - **Pin 4** (round pad with silkscreen GND symbol, nearest `U1` pin-1 dot) = **GND** (verified from PCB photo).
   - With power ON, measure pins 1, 2, 3 relative to GND:
     - Constant `3.3 V` = **VCC** (DO NOT connect to USB-UART adapter VCC!).
     - `3.3 V` that flickers/drops briefly during power-on = **TX** (connect to adapter **RX**).
     - Floating or steady `~3.3 V` with no boot activity = **RX** (connect to adapter **TX**).
   - Serial settings: **`38400` baud, `8N1`, no flow control** (verified from Realtek RTL8196E SDK).

---

## Step 2 — Full 1 MiB SPI Flash Backup (`flashrom`) — MANDATORY

1. Unplug the router's 9V power adapter before attaching the SOIC-8 test clip to `U503` (use the correct 3.3V or 1.8V supply verified in Step 1).
2. Read the entire 1 MiB chip **twice** and confirm identical SHA-256 digests:
   ```bash
   flashrom -p ch341a_spi -r f6_stock_backup_1.bin
   flashrom -p ch341a_spi -r f6_stock_backup_2.bin
   sha256sum f6_stock_backup_1.bin f6_stock_backup_2.bin
   ls -l f6_stock_backup_1.bin   # MUST be exactly 1,048,576 bytes (1 MiB)
   ```
   *(If `flashrom` reports an unrecognized JEDEC ID for `H25S80`, note the exact printed JEDEC ID and verify against a matching 8 Mbit chip definition with `-c` — never force-write until two consecutive reads match byte-for-byte and contain valid `cs6c` at offset `0x8000`!)*
3. Verify the backup contains Realtek `cs6c` at `0x8000` before doing anything else:
   ```bash
   python3 -c "b=open('f6_stock_backup_1.bin','rb').read(); print(len(b), b[0x8000:0x8004])"
   # Expected: 1048576 b'cs6c'
   ```
4. Store `f6_stock_backup_1.bin` safely off the router permanently.

---

## Step 3 — (Strongly Recommended) Rebuild Minimal OS from YOUR Own Backup

Pre-built `out/tenda-f6-minimal-os.bin` is built from official Tenda `US_F3V3.0re_V12.01.01.63_multi_TDE01.bin` (`RTL8196E + RTL8192ER`, matching your live `index.html`). To guarantee **100% identical GPIO/LED/switch mapping** for your specific `10032374 V3.1` board, rebuild directly from your Step 2 SPI backup:

```bash
python3 build/build_minimal_os.py \
  --input f6_stock_backup_1.bin \
  --overlay overlay/www \
  --output out/tenda-f6-minimal-os-from-dump.bin \
  --size-report out/SIZE_REPORT_FROM_DUMP.md \
  --reproduce-stock
```

*(Note: `build_minimal_os.py` automatically detects whether your router's stock eCos binary uses `src/aes_cbc.c` (`__enc=`) or plaintext POST and configures `crypto.js` automatically!)*

---

## Step 4 — UART Capture & Bootloader TFTP Test-Boot First (Before Flashing)

1. Connect your 3.3V USB-UART adapter (`GND`, `TX↔RX`, `RX↔TX` — never `VCC`) and open a serial terminal at **`38400 8N1`**.
2. Connect your PC Ethernet to a **LAN** port (`LAN1`–`LAN3`) and set a static PC IP: `192.168.1.10 / 255.255.255.0`.
3. Power on the router and capture the full stock boot log (record the SPI JEDEC ID and `Envram`/`Nvram` base addresses printed at boot).
4. Power-cycle and repeatedly press **`ESC`** in the serial terminal during the first 1 second to enter Realtek bootcode (`<RealTek>`).
5. **RAM-only test check (`<RealTek>` prompt):**
   - Check available commands with `?` or `help` at `<RealTek>`.
   - **Important Realtek bootcode caveat:** Standard Realtek TFTP upload (`tftp -i 192.168.1.6 PUT image.bin`) inspects the `cs6c` header (`burnAddr=0x8000`) and **auto-flashes SPI flash** when a valid `cs6c` header is sent!
   - To do a **true RAM-only test boot without writing flash**:
     1. Strip the 28-byte `RTK0` header AND 16-byte `cs6c` header (leaving the raw MIPS LZMA stub starting at `0x80500000`, i.e., `out/tenda-f6-minimal-os.bin` from offset `0x2C` to `0x2C + body_len - 2`):
        ```bash
        python3 -c "import struct; b=open('out/tenda-f6-minimal-os.bin','rb').read(); blen=struct.unpack('>I',b[0x28:0x2c])[0]; open('out/ramtest.bin','wb').write(b[0x2c:0x2c+blen-2])"
        ```
     2. Only if `<RealTek>` supports raw RAM load + jump (check `help` for `tftp` load address / `j 80500000` — **UNVERIFIED** on your specific Tenda bootcode build): upload `ramtest.bin` to `0x80500000` and execute `j 80500000`.
     3. Watch UART for `Xdecompressing kernel:` → `done decompressing kernel.` → `start address: 0x800004c4` → eCos boot, then open `http://192.168.0.1/` and verify login/status/Wi-Fi.

---

## Step 5 — Persistent Flash Write (Choose One Verified Method)

### Method 1 — Web UI Firmware Upgrade (Simplest, Uses Verified `RTK0` + `cs6c` Checksums)
1. Connect via **wired Ethernet** (`LAN1`–`LAN3`) to `http://192.168.0.1/`.
2. Go to **Administration → Firmware Upgrade** and upload `out/tenda-f6-minimal-os-from-dump.bin` (or `out/tenda-f6-minimal-os.bin` after verifying SHA-256).
3. Wait ~60 seconds without cutting power. Do NOT disconnect Ethernet.
4. Once rebooted, browse to `http://192.168.0.1/` (clear browser cache / Ctrl+F5).

### Method 2 — Realtek Bootcode TFTP Flash (When `<RealTek>` Prompt Is Active)
Realtek bootcode expects the **`cs6c`** image (starting at offset `0x1C`, WITHOUT the 28-byte Tenda `RTK0` wrapper!):
```bash
python3 -c "import struct; b=open('out/tenda-f6-minimal-os.bin','rb').read(); blen=struct.unpack('>I',b[0x28:0x2c])[0]; open('out/tftp_cs6c.bin','wb').write(b[0x1c:0x2c+blen])"
```
Then from PC (`192.168.1.10`):
```bash
tftp -i 192.168.1.6 PUT out/tftp_cs6c.bin
```
Watch UART until `Flash Write Succeeded!` and automatic reboot.

### Method 3 — External SPI Programmer (Guaranteed Preserves Bootcode + RF Calibration)
Splice the new `cs6c` image directly into your verified 1 MiB backup at `0x008000` (keeping `0x000000..0x007FFF` and `0x0F0000..0x0FFFFF` 100% untouched):
```bash
python3 -c "
import struct
spi = bytearray(open('f6_stock_backup_1.bin','rb').read())
fw = open('out/tenda-f6-minimal-os-from-dump.bin','rb').read()
blen = struct.unpack('>I', fw[0x28:0x2c])[0]
cs6c = fw[0x1c:0x2c+blen]
assert 0x8000 + len(cs6c) <= 0xF0000
spi[0x8000:0xF0000] = cs6c + b'\xff' * (0xF0000 - 0x8000 - len(cs6c))
open('out/spi_1mb_flashable.bin','wb').write(spi)
"
flashrom -p ch341a_spi -w out/spi_1mb_flashable.bin
```

---

## Step 6 — Brick Recovery Procedure

- **Soft brick (corrupt firmware, bootloader intact):**
  1. Connect UART (`38400 8N1`) + Ethernet (`192.168.1.10`).
  2. Power on and hit `ESC` to enter `<RealTek>` (if firmware checksum fails, bootcode automatically drops into TFTP wait mode on `192.168.1.6`).
  3. Send your extracted stock `cs6c` image via `tftp -i 192.168.1.6 PUT stock_cs6c.bin`.
- **Hard brick (no UART output or bootcode unresponsive):**
  1. Disconnect 9V power, clamp SOIC-8 SPI programmer to `U503` (at verified voltage from Step 1).
  2. Restore your untouched full backup:
     ```bash
     flashrom -p ch341a_spi -w f6_stock_backup_1.bin -v
     ```
  3. Remove clip, power on, and verify stock router boots normally at `192.168.0.1`.
