#!/usr/bin/env bash
set -euo pipefail

# Tenda F6 Minimal OS Build Script
# Created by Ruhul Amin Bokshi
#
# Usage:
#   ./build/build.sh [path/to/stock_or_spi_dump.bin]

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
INPUT_BIN="${1:-$ROOT_DIR/stock_fw/US_F3V3.0re_V12.01.01.63_multi_TDE01.bin}"
OUT_BIN="$ROOT_DIR/out/tenda-f6-minimal-os.bin"
TFTP_BIN="$ROOT_DIR/out/tenda-f6-minimal-os-tftp-cs6c.bin"
SIZE_REPORT="$ROOT_DIR/out/SIZE_REPORT.md"

if [ ! -f "$INPUT_BIN" ]; then
  echo "ERROR: Base stock firmware not found: $INPUT_BIN" >&2
  echo "Provide a stock Tenda RTL8196E+RTL8192ER .bin or your 1 MiB SPI flashrom dump." >&2
  exit 1
fi

python3 "$ROOT_DIR/build/build_minimal_os.py" \
  --input "$INPUT_BIN" \
  --overlay "$ROOT_DIR/overlay/www" \
  --output "$OUT_BIN" \
  --tftp-output "$TFTP_BIN" \
  --size-report "$SIZE_REPORT" \
  --domain "customwifi.com" \
  --reproduce-stock

echo "Running verification suite..."
python3 -m unittest discover -s "$ROOT_DIR/tests" -v
