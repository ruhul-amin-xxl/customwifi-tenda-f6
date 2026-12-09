#!/usr/bin/env python3
"""
Reproducible Minimal OS Firmware Builder for Tenda F6 (RTL8196E + RTL8192ER, 1 MiB Flash / 8 MiB RAM)
Created by Ruhul Amin Bokshi

Architecture:
  Stock hardware (1 MiB SPI NOR H25S80 + 8 MiB SDRAM M12L64164A-5T) runs Realtek/Tenda eCos 3.0 RTOS
  (Linux + RTL8192ER driver exceeds both 1 MiB flash and 8 MiB RAM). This builder takes a verified stock
  RTL8196E + RTL8192ER eCos firmware image (or a raw 1 MiB SPI flash dump), verifies its headers and
  checksums, replaces the entire bloated ~889 KiB GoAhead ReasyUI ROMFS in-place with our ultra-minimal
  custom OS web UI (~20 KiB), keeps every eCos kernel/driver/data/BSS address 100% invariant, relocates
  the Realtek MIPS LZMA stub cleanly (verified 0-byte-diff across official Tenda builds), recomputes
  both Realtek cs6c and Tenda RTK0 checksums, and enforces the 1 MiB SPI flash partition budget.
"""

from __future__ import annotations

import argparse
import hashlib
import lzma
import pathlib
import re
import struct
import sys
import zlib
from dataclasses import dataclass
from typing import Dict, List, Tuple

ECOS_LOAD_BASE = 0x80000400
STUB_LOAD_BASE = 0x80500000
BURN_ADDR_DEFAULT = 0x00008000
FLASH_TOTAL_SIZE = 0x100000  # 1,048,576 bytes (1 MiB H25S80)
# Top 64 KiB (0x0F0000..0x0FFFFF) reserved for Tenda NVRAM/ENVRAM/SNVRAM safety margin.
# Note: Official F6V5.0re burns up to 0x0F4402, F3V3.0re burns up to 0x0E4802.
MAX_FIRMWARE_END_ADDR = 0x0F0000  # 960 KiB ceiling => max cs6c body_len = 0xE8000 (928 KiB)

# Verified relocation table for Realtek RSDK-1.5.7p1 MIPS LZMA decompressor stub (10,248 bytes).
# Every single differing instruction between official US_F3V3.0re_V12.01.01.63 and
# US_F6V5.0re_V12.02.02.77 is accounted for (0/10,248 bytes unmatched).
# Format: (stub_byte_offset, kind, target_symbol, symbol_offset)
#   kind == "lui":  updates upper 16 bits for target_va (with MIPS signed-16bit carry)
#   kind == "lo16": updates lower 16 bits for target_va
STUB_RELOCS: List[Tuple[int, str, str, int]] = [
    (0x0018, "lui", "bss", 0x000),
    (0x001C, "lo16", "bss", 0x000),
    (0x0020, "lui", "bss", 0x000),
    (0x0024, "lo16", "bss", 0x000),
    (0x0204, "lui", "bss", 0x000),
    (0x021C, "lo16", "bss", 0x000),
    (0x0220, "lui", "bss", 0x004),
    (0x0228, "lo16", "bss", 0x004),
    (0x0250, "lui", "bss", 0x008),
    (0x0258, "lo16", "bss", 0x008),
    (0x02A0, "lo16", "bss", 0x008),
    (0x0DBC, "lui", "bss", 0x010),
    (0x0DD4, "lo16", "bss", 0x010),
    (0x0DEC, "lo16", "bss", 0x010),
    (0x11C8, "lui", "bss", 0x410),
    (0x11CC, "lo16", "bss", 0x410),
    (0x1234, "lui", "bss", 0x410),
    (0x1238, "lo16", "bss", 0x410),
    (0x127C, "lui", "bss", 0x410),  # branch delay slot -> 0x129C
    (0x128C, "lui", "bss", 0x410),  # branch delay slot -> 0x129C
    (0x1298, "lui", "bss", 0x410),
    (0x129C, "lo16", "bss", 0x410),
    (0x15B8, "lui", "bss", 0x420),
    (0x15BC, "lo16", "bss", 0x420),
    (0x15C0, "lui", "bss", 0x418),
    (0x15C4, "lo16", "bss", 0x418),
    (0x15CC, "lui", "bss", 0x41C),
    (0x15D4, "lo16", "bss", 0x41C),
    (0x15DC, "lui", "bss", 0x414),
    (0x15E4, "lo16", "bss", 0x414),
    (0x15F8, "lui", "bss", 0x008),
    (0x1608, "lo16", "bss", 0x008),
    (0x16F4, "lui", "bss", 0x418),  # branch delay slot -> 0x1708
    (0x1704, "lui", "bss", 0x418),
    (0x1708, "lo16", "bss", 0x418),
    (0x1714, "lui", "bss", 0x418),  # branch delay slot -> 0x1728
    (0x1724, "lui", "bss", 0x418),
    (0x1728, "lo16", "bss", 0x418),
    (0x172C, "lui", "bss", 0x41C),
    (0x1730, "lo16", "bss", 0x41C),
    (0x174C, "lo16", "bss", 0x418),
    (0x1760, "lui", "lzma_end", 0x000),
    (0x1768, "lo16", "lzma_end", 0x000),
]


def split_mips_hi_lo(addr: int) -> Tuple[int, int]:
    lo = addr & 0xFFFF
    hi = ((addr >> 16) + (1 if lo >= 0x8000 else 0)) & 0xFFFF
    return hi, lo


def combine_mips_hi_lo(hi: int, lo: int) -> int:
    simm = lo - 0x10000 if lo >= 0x8000 else lo
    return ((hi << 16) + simm) & 0xFFFFFFFF


def compute_cs6c_checksum(body_without_csum: bytes) -> bytes:
    if len(body_without_csum) % 2 != 0:
        raise ValueError("cs6c body without checksum must be 2-byte aligned")
    words = struct.unpack(f">{len(body_without_csum) // 2}H", body_without_csum)
    csum = (-sum(words)) & 0xFFFF
    return struct.pack(">H", csum)


def verify_cs6c_checksum(body_with_csum: bytes) -> int:
    if len(body_with_csum) % 2 != 0:
        return -1
    words = struct.unpack(f">{len(body_with_csum) // 2}H", body_with_csum)
    return sum(words) & 0xFFFF


def compute_rtk0_crc(payload_from_0x0c: bytes) -> int:
    return (~zlib.crc32(payload_from_0x0c)) & 0xFFFFFFFF


@dataclass
class RomfsEntry:
    table_off: int
    path: str
    path_off: int
    data_off: int
    size: int


@dataclass
class ParsedImage:
    source_kind: str  # "rtk0" or "spi_dump"
    rtk0_field_c: int
    start_addr: int
    burn_addr: int
    orig_total_size: int
    orig_body_len: int
    stub: bytes
    lzma_stream_len: int
    uncomp_size: int
    ecos_bin: bytes
    romfs_table_start: int
    romfs_table_end: int
    romfs_data_start: int
    romfs_data_end: int
    romfs_entries: List[RomfsEntry]
    has_aes_backend: bool
    old_bss_va: int
    old_lzma_end_va: int


def parse_input_firmware(raw: bytes) -> ParsedImage:
    if raw[:4] == b"RTK0":
        source_kind = "rtk0"
        magic, total_len, hdr_crc, field_c, cs6c_off = struct.unpack("<4sIIII", raw[:20])
        if total_len != len(raw):
            raise ValueError(f"RTK0 total_len mismatch: header={total_len}, file={len(raw)}")
        calc_crc = compute_rtk0_crc(raw[0x0C:])
        if calc_crc != hdr_crc:
            raise ValueError(f"RTK0 CRC32 mismatch: header=0x{hdr_crc:08x}, calc=0x{calc_crc:08x}")
        if cs6c_off != 0x1C:
            raise ValueError(f"Unexpected cs6c offset 0x{cs6c_off:x} (expected 0x1c)")
    elif len(raw) == FLASH_TOTAL_SIZE and raw[0x8000:0x8004] == b"cs6c":
        source_kind = "spi_dump"
        cs6c_off = 0x8000
        field_c = 0x00010000
    else:
        raise ValueError("Input must be a Tenda RTK0 firmware .bin or a 1 MiB SPI dump with cs6c at 0x8000")

    tag, start_addr, burn_addr, body_len = struct.unpack(">4sIII", raw[cs6c_off : cs6c_off + 16])
    if tag != b"cs6c":
        raise ValueError(f"Expected cs6c header at 0x{cs6c_off:x}, got {tag!r}")
    if start_addr != STUB_LOAD_BASE:
        raise ValueError(f"Unexpected start_addr 0x{start_addr:08x} (expected 0x{STUB_LOAD_BASE:08x})")

    body_off = cs6c_off + 16
    body = raw[body_off : body_off + body_len]
    if len(body) != body_len:
        raise ValueError("Truncated cs6c body")
    csum_res = verify_cs6c_checksum(body)
    if csum_res != 0:
        raise ValueError(f"Invalid cs6c 16-bit checksum: sum=0x{csum_res:04x} (expected 0x0000)")

    # Locate LZMA stream header (props=0x5d, dict=8 MiB) inside cs6c body
    lzma_rel = body.find(b"\x5d\x00\x00\x80\x00")
    if lzma_rel == -1:
        raise ValueError("Could not find LZMA header (5d 00 00 80 00) inside cs6c body")
    stub = body[:lzma_rel]
    if len(stub) != 10248:
        raise ValueError(f"Unexpected MIPS LZMA stub length {len(stub)} (expected 10248)")

    # Verify old BSS and LZMA_END symbols inside MIPS stub
    hi_bss = struct.unpack(">I", stub[0x0018:0x001C])[0] & 0xFFFF
    lo_bss = struct.unpack(">I", stub[0x001C:0x0020])[0] & 0xFFFF
    old_bss_va = combine_mips_hi_lo(hi_bss, lo_bss)

    hi_end = struct.unpack(">I", stub[0x1760:0x1764])[0] & 0xFFFF
    lo_end = struct.unpack(">I", stub[0x1768:0x176C])[0] & 0xFFFF
    old_lzma_end_va = combine_mips_hi_lo(hi_end, lo_end)

    verify_stub_matches_symbols(stub, old_bss_va, old_lzma_end_va)

    props, dict_sz, uncomp_size = struct.unpack("<BIQ", body[lzma_rel : lzma_rel + 13])
    if props != 0x5D or dict_sz != 8 * 1024 * 1024:
        raise ValueError(f"Unexpected LZMA params props=0x{props:02x} dict={dict_sz}")

    ecos_bin, lzma_stream_len = decompress_ecos_lzma(body[lzma_rel : body_len - 2])

    # Locate GoAhead websRomPageIndex table
    tbl_start, tbl_end, entries = locate_webs_rom_page_index(ecos_bin)
    data_start = min(e.data_off for e in entries)
    data_end = max(e.data_off + e.size for e in entries)

    # Detect whether backend src/aes_cbc.c is compiled into eCos code outside ROMFS
    ecos_without_romfs = ecos_bin[:data_start] + ecos_bin[data_end:]
    has_aes_backend = (b"AbDu2ZdTFut6eQ7f" in ecos_without_romfs) and (b"__enc=" in ecos_without_romfs)

    return ParsedImage(
        source_kind=source_kind,
        rtk0_field_c=field_c,
        start_addr=start_addr,
        burn_addr=burn_addr,
        orig_total_size=len(raw),
        orig_body_len=body_len,
        stub=stub,
        lzma_stream_len=lzma_stream_len,
        uncomp_size=uncomp_size,
        ecos_bin=ecos_bin,
        romfs_table_start=tbl_start,
        romfs_table_end=tbl_end,
        romfs_data_start=data_start,
        romfs_data_end=data_end,
        romfs_entries=entries,
        has_aes_backend=has_aes_backend,
        old_bss_va=old_bss_va,
        old_lzma_end_va=old_lzma_end_va,
    )


def verify_stub_matches_symbols(stub: bytes, bss_va: int, lzma_end_va: int) -> None:
    for off, kind, sym, sym_off in STUB_RELOCS:
        word = struct.unpack(">I", stub[off : off + 4])[0]
        target = (bss_va if sym == "bss" else lzma_end_va) + sym_off
        exp_hi, exp_lo = split_mips_hi_lo(target)
        op = (word >> 26) & 0x3F
        imm = word & 0xFFFF
        if kind == "lui":
            if op != 0x0F or imm != exp_hi:
                raise ValueError(
                    f"Stub mismatch at +0x{off:04x}: expected lui 0x{exp_hi:04x}, got op=0x{op:02x} imm=0x{imm:04x}"
                )
        else:
            if op not in (0x09, 0x23, 0x2B) or imm != exp_lo:
                raise ValueError(
                    f"Stub mismatch at +0x{off:04x}: expected lo16 0x{exp_lo:04x}, got op=0x{op:02x} imm=0x{imm:04x}"
                )


def relocate_stub(stub: bytes, new_bss_va: int, new_lzma_end_va: int) -> bytes:
    buf = bytearray(stub)
    for off, kind, sym, sym_off in STUB_RELOCS:
        word = struct.unpack(">I", buf[off : off + 4])[0]
        target = (new_bss_va if sym == "bss" else new_lzma_end_va) + sym_off
        hi, lo = split_mips_hi_lo(target)
        new_imm = hi if kind == "lui" else lo
        new_word = (word & 0xFFFF0000) | new_imm
        struct.pack_into(">I", buf, off, new_word)
    verify_stub_matches_symbols(bytes(buf), new_bss_va, new_lzma_end_va)
    return bytes(buf)


def locate_webs_rom_page_index(ecos_bin: bytes) -> Tuple[int, int, List[RomfsEntry]]:
    pos = -1
    for candidate in (b"/css/reasyui.css\x00", b"/index.html\x00"):
        search_from = 0
        while True:
            anchor = ecos_bin.find(candidate, search_from)
            if anchor == -1:
                break
            anchor_ptr = struct.pack(">I", ECOS_LOAD_BASE + anchor)
            hit = ecos_bin.find(anchor_ptr)
            if hit != -1 and hit + 16 <= len(ecos_bin):
                p_path, p_data, sz, p_pos = struct.unpack(">IIII", ecos_bin[hit : hit + 16])
                if (
                    p_path == ECOS_LOAD_BASE + anchor
                    and ECOS_LOAD_BASE <= p_data < ECOS_LOAD_BASE + len(ecos_bin)
                    and p_pos == 0
                    and 0 < sz < 1_000_000
                ):
                    pos = hit
                    break
            search_from = anchor + 1
        if pos != -1:
            break
    if pos == -1:
        raise ValueError("Could not locate websRomPageIndex table in eCos image")

    # Walk backward to first entry
    start = pos
    while start >= 16:
        p_path, p_data, sz, p_pos = struct.unpack(">IIII", ecos_bin[start - 16 : start])
        if (
            ECOS_LOAD_BASE <= p_path < ECOS_LOAD_BASE + len(ecos_bin)
            and ECOS_LOAD_BASE <= p_data < ECOS_LOAD_BASE + len(ecos_bin)
            and ecos_bin[p_path - ECOS_LOAD_BASE : p_path - ECOS_LOAD_BASE + 1] == b"/"
            and p_pos == 0
            and sz < 1_000_000
        ):
            start -= 16
        else:
            break

    # Walk forward to NULL terminator
    entries: List[RomfsEntry] = []
    cur = start
    while cur + 16 <= len(ecos_bin):
        p_path, p_data, sz, p_pos = struct.unpack(">IIII", ecos_bin[cur : cur + 16])
        if p_path == 0 and p_data == 0:
            break
        poff = p_path - ECOS_LOAD_BASE
        doff = p_data - ECOS_LOAD_BASE
        end0 = ecos_bin.find(b"\x00", poff, poff + 160)
        if end0 == -1:
            raise ValueError(f"Unterminated ROMFS path at 0x{poff:x}")
        pname = ecos_bin[poff:end0].decode("ascii")
        entries.append(RomfsEntry(cur, pname, poff, doff, sz))
        cur += 16

    if len(entries) < 3:
        raise ValueError(f"Suspiciously small websRomPageIndex ({len(entries)} entries)")
    return start, cur, entries


def decompress_ecos_lzma(lzma_blob: bytes) -> Tuple[bytes, int]:
    """Decode Realtek LZMA-alone stream matching Realtek LzmaDecode.c (exact outSize stop)."""
    props, dict_sz, uncomp_size = struct.unpack("<BIQ", lzma_blob[:13])
    lc = props % 9
    rem = props // 9
    lp = rem % 5
    pb = rem // 5
    raw_dec = lzma.LZMADecompressor(
        format=lzma.FORMAT_RAW,
        filters=[{"id": lzma.FILTER_LZMA1, "lc": lc, "lp": lp, "pb": pb, "dict_size": dict_sz}],
    )
    out = raw_dec.decompress(lzma_blob[13:], max_length=uncomp_size)
    if len(out) != uncomp_size:
        raise ValueError(f"LZMA decompress size mismatch: got {len(out)}, expected {uncomp_size}")
    # Also try FORMAT_ALONE to measure exact consumed length if stream has no EOPM
    consumed = len(lzma_blob)
    try:
        ad = lzma.LZMADecompressor(format=lzma.FORMAT_ALONE)
        aout = ad.decompress(lzma_blob)
        if ad.eof and len(aout) == uncomp_size:
            consumed = len(lzma_blob) - len(ad.unused_data)
    except lzma.LZMAError:
        if raw_dec.eof:
            consumed = len(lzma_blob) - len(raw_dec.unused_data)
    return out, consumed


def compress_ecos_lzma(ecos_bin: bytes) -> bytes:
    """Compress eCos binary with exact Realtek-compatible LZMA alone header (props=0x5d, dict=8MB, exact uncomp_sz)."""
    lc, lp, pb = 3, 0, 2
    dict_size = 8 * 1024 * 1024
    filters = [
        {
            "id": lzma.FILTER_LZMA1,
            "dict_size": dict_size,
            "lc": lc,
            "lp": lp,
            "pb": pb,
            "nice_len": 273,
            "mf": lzma.MF_BT4,
            "mode": lzma.MODE_NORMAL,
        }
    ]
    raw_stream = lzma.compress(ecos_bin, format=lzma.FORMAT_RAW, filters=filters)
    props = (pb * 5 + lp) * 9 + lc  # 0x5d
    hdr = struct.pack("<BIQ", props, dict_size, len(ecos_bin))
    return hdr + raw_stream


def pack_image(
    parsed: ParsedImage,
    new_ecos: bytes,
    keep_stub: bool = False,
) -> Tuple[bytes, Dict[str, int]]:
    if len(new_ecos) != parsed.uncomp_size:
        raise ValueError(f"eCos size must stay invariant ({len(new_ecos)} != {parsed.uncomp_size})")

    lzma_bytes = compress_ecos_lzma(new_ecos)
    # Verify decompression round-trip immediately (matching Realtek LzmaDecode.c exact outSize stop)
    dec_chk, _ = decompress_ecos_lzma(lzma_bytes)
    if dec_chk != new_ecos:
        raise RuntimeError("LZMA round-trip verification failed!")

    stub_len = len(parsed.stub)
    if keep_stub:
        new_body_no_csum_len = parsed.orig_body_len - 2
        if stub_len + len(lzma_bytes) + 6 > new_body_no_csum_len:
            raise ValueError("Compressed LZMA exceeds stock body size under --keep-stub")
        new_stub = parsed.stub
        new_bss_va = parsed.old_bss_va
        new_lzma_end_va = parsed.old_lzma_end_va
    else:
        # Match Realtek linker alignment: 6 trailing bytes after LZMA stream, 4-byte aligned, then 1 KiB BSS align
        new_lzma_end_rel = (stub_len + len(lzma_bytes) + 6 + 3) & ~3
        new_bss_rel = (new_lzma_end_rel + 0x3FF) & ~0x3FF
        if new_bss_rel - new_lzma_end_rel < 0x10:
            new_bss_rel += 0x400
        new_lzma_end_va = STUB_LOAD_BASE + new_lzma_end_rel
        new_bss_va = STUB_LOAD_BASE + new_bss_rel
        new_stub = relocate_stub(parsed.stub, new_bss_va, new_lzma_end_va)
        new_body_no_csum_len = new_bss_rel

    pad_before_csum = new_body_no_csum_len - stub_len - len(lzma_bytes)
    if pad_before_csum < 6:
        raise ValueError("Insufficient tail space before cs6c checksum")

    body_no_csum = new_stub + lzma_bytes + (b"\x00" * pad_before_csum)
    csum_bytes = compute_cs6c_checksum(body_no_csum)
    body = body_no_csum + csum_bytes
    if verify_cs6c_checksum(body) != 0:
        raise RuntimeError("cs6c checksum self-check failed")

    body_len = len(body)
    burn_end = parsed.burn_addr + body_len
    if burn_end > MAX_FIRMWARE_END_ADDR:
        raise ValueError(
            f"OVER FLASH BUDGET: burn end 0x{burn_end:06x} exceeds ceiling 0x{MAX_FIRMWARE_END_ADDR:06x} "
            f"(body_len={body_len:,} B)"
        )

    cs6c_hdr = struct.pack(">4sIII", b"cs6c", parsed.start_addr, parsed.burn_addr, body_len)
    unpadded_len = 0x1C + len(cs6c_hdr) + body_len
    total_len = (unpadded_len + 0xFFF) & ~0xFFF  # 4 KiB SPI sector alignment
    tail_pad = total_len - unpadded_len

    # Build RTK0 header (28 bytes)
    payload_after_crc = (
        struct.pack("<IIII", parsed.rtk0_field_c, 0x1C, 0, 0)
        + cs6c_hdr
        + body
        + (b"\x00" * tail_pad)
    )
    rtk0_crc = compute_rtk0_crc(payload_after_crc)
    out_bin = struct.pack("<4sII", b"RTK0", total_len, rtk0_crc) + payload_after_crc

    stats = {
        "stub_bytes": stub_len,
        "lzma_bytes": len(lzma_bytes),
        "cs6c_body_bytes": body_len,
        "total_bin_bytes": len(out_bin),
        "burn_addr": parsed.burn_addr,
        "burn_end": burn_end,
        "free_before_nvram_bytes": MAX_FIRMWARE_END_ADDR - burn_end,
        "free_before_1mb_end_bytes": FLASH_TOTAL_SIZE - burn_end,
        "new_bss_va": new_bss_va,
        "new_lzma_end_va": new_lzma_end_va,
    }
    return out_bin, stats


DEFAULT_LOGIN_DOMAIN = "customwifi.com"
STOCK_DOMAIN_SLOT = b"www.tendawifi.com\x00\x00\x00"  # 20 bytes @ 0x16f55c (+0=www., +4=bare domain)


def patch_login_domain(ecos_bytes: bytes, domain: str) -> Tuple[bytes, int]:
    """
    In-place patch of the single 20-byte 'www.tendawifi.com\\x00\\x00\\x00' string slot in eCos .rodata.
    Verified in MIPS16e disassembly:
      - +0 ('www.<domain>') referenced by dnsmasq (0x02b0dc), ip_forward (0x1311d4),
        bridge_input (0x14a758), and router_defaults['wan_domain'] (0x19c450)
      - +4 ('<domain>') referenced by dnsmasq (0x02b0d8), ip_forward (0x1311d0),
        and bridge_input (0x14a754)
      - All 3 DNS hijack checks call pure NUL-terminated strcmp (0x8011e604), zero hardcoded lengths.
    """
    dom = domain.strip().lower()
    if dom.startswith("www."):
        dom = dom[4:]
    if not re.fullmatch(r"[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+", dom):
        raise ValueError(f"Invalid login domain: {domain!r}")
    full = f"www.{dom}".encode("ascii")
    if len(full) + 1 > len(STOCK_DOMAIN_SLOT):
        raise ValueError(
            f"Domain {dom!r} too long for 20-byte in-place slot (max bare domain length is 15 chars, got {len(dom)})"
        )
    idx = ecos_bytes.find(STOCK_DOMAIN_SLOT)
    if idx == -1:
        # Allow re-patching an already-patched image anchored between wan0_domain and wl0_wme_sta_vo
        anchor_prev = b"wan0_domain\x00"
        anchor_next = b"wl0_wme_sta_vo\x00"
        p = ecos_bytes.find(anchor_prev)
        if p != -1:
            cand = p + len(anchor_prev)
            if ecos_bytes[cand + len(STOCK_DOMAIN_SLOT) : cand + len(STOCK_DOMAIN_SLOT) + len(anchor_next)] == anchor_next:
                idx = cand
    if idx == -1:
        raise RuntimeError("Could not locate 20-byte www.tendawifi.com domain slot in eCos binary")

    replacement = full + (b"\x00" * (len(STOCK_DOMAIN_SLOT) - len(full)))
    assert len(replacement) == len(STOCK_DOMAIN_SLOT)
    patched = bytearray(ecos_bytes)
    patched[idx : idx + len(STOCK_DOMAIN_SLOT)] = replacement
    return bytes(patched), idx


def patch_upstream_hostname_to_router(ecos_bytes: bytes) -> bytes:
    """
    Ensure the upstream DHCP client (wandhcpc, DHCP Option 12 Host Name) always identifies
    this secondary router to the main router strictly as 'router' (instead of 'Tenda'),
    even on units whose existing NVRAM still holds wan0_hostname=Tenda.

    Verified in MIPS16e disassembly of US_F3V3.0re_V12.01.01.63:
      - Exact NUL-bounded 'router\\0' string in .rodata @ file 0x17129c (VA 0x8017169c)
      - router_defaults['wan0_hostname'] entries @ 0x19bd68 & 0x284ecc
      - wandhcpc hostname loader @ 0x00cfb0..0x00cfc5 + literal pool word @ 0x00d384
    """
    router_str_off = 0x17129C
    if ecos_bytes[router_str_off - 1 : router_str_off + 7] != b"\x00router\x00":
        return ecos_bytes  # Only apply to verified F3V3/F6 RTL8192ER binary layout

    router_va = struct.pack(">I", ECOS_LOAD_BASE + router_str_off)  # 0x8017169c
    wan0_host_key_va = struct.pack(">I", 0x801695E8)                # "wan0_hostname"
    tenda_val_va = struct.pack(">I", 0x8016EA38)                    # "Tenda"

    buf = bytearray(ecos_bytes)

    # 1. Patch compiled-in router_defaults['wan0_hostname'] = "router"
    for tbl_off in (0x19BD68, 0x284ECC):
        if buf[tbl_off : tbl_off + 8] == wan0_host_key_va + tenda_val_va:
            buf[tbl_off + 4 : tbl_off + 8] = router_va

    # 2. Patch wandhcpc runtime loader so existing NVRAM (wan0_hostname=Tenda) also sends "router"
    stock_code = bytes.fromhex("b4f518009059650067022a01b0dbb4f2180090596500")
    patched_code = bytes.fromhex("b2f565006500650067022a01b0dbb2f2650065006500")
    if buf[0x00D384:0x00D388] == wan0_host_key_va and buf[0x00CFB0:0x00CFC6] == stock_code:
        buf[0x00D384:0x00D388] = router_va
        buf[0x00CFB0:0x00CFC6] = patched_code

    return bytes(buf)


def inject_overlay_romfs(
    parsed: ParsedImage,
    overlay_dir: pathlib.Path,
    login_domain: str = DEFAULT_LOGIN_DOMAIN,
) -> Tuple[bytes, List[Tuple[str, int, int]], int]:
    """
    Replace websRomPageIndex entries and ROMFS data region in-place without shifting ANY
    address outside [romfs_table_start, romfs_table_end), [romfs_data_start, romfs_data_end),
    and the verified login-domain / upstream-hostname patches.
    """
    base_ecos, domain_off = patch_login_domain(parsed.ecos_bin, login_domain)
    base_ecos = patch_upstream_hostname_to_router(base_ecos)
    ecos = bytearray(base_ecos)

    # First pass: load raw files and resolve compile-time tokens
    raw_map: Dict[str, bytes] = {}
    for p in sorted(overlay_dir.rglob("*")):
        if p.is_file():
            rel = "/" + p.relative_to(overlay_dir).as_posix()
            data = p.read_bytes()
            if rel.endswith((".js", ".html", ".json")):
                if b"__TENDA_AES_ENABLED__" in data:
                    flag = b"true" if parsed.has_aes_backend else b"false"
                    data = data.replace(b"/*__TENDA_AES_ENABLED__*/true", flag)
                    data = data.replace(b"__TENDA_AES_ENABLED__", flag)
                if b"__LOGIN_DOMAIN__" in data:
                    data = data.replace(b"__LOGIN_DOMAIN__", login_domain.encode("ascii"))
            raw_map[rel] = data

    # Compute deterministic 8-hex content hashes to defeat GoAhead's 'Last-modified: 1970' browser cache on PC
    asset_hashes: Dict[str, bytes] = {}
    for asset_name in ("style.css", "crypto.js", "app.js"):
        key = "/" + asset_name
        if key in raw_map:
            asset_hashes[asset_name] = hashlib.sha256(raw_map[key]).hexdigest()[:8].encode("ascii")

    overlay_files: List[Tuple[str, bytes]] = []
    for rel, data in raw_map.items():
        if rel.endswith((".html", ".js")):
            for asset_name, hval in asset_hashes.items():
                needle = f"./{asset_name}".encode("ascii")
                busted = f"./{asset_name}?v=".encode("ascii") + hval
                # Replace ./asset.ext when followed by quote (not already carrying ?v=)
                data = data.replace(needle + b'"', busted + b'"')
                data = data.replace(needle + b"'", busted + b"'")
        overlay_files.append((rel, data))

    max_entries = (parsed.romfs_table_end - parsed.romfs_table_start) // 16
    if len(overlay_files) > max_entries:
        raise ValueError(
            f"Too many overlay files ({len(overlay_files)} > max stock table slots {max_entries})"
        )

    # Zero-fill the entire original ROMFS data region (high compressibility!)
    data_capacity = parsed.romfs_data_end - parsed.romfs_data_start
    ecos[parsed.romfs_data_start : parsed.romfs_data_end] = b"\x00" * data_capacity

    # Zero-fill the entire original websRomPageIndex table (entries + terminator)
    ecos[parsed.romfs_table_start : parsed.romfs_table_end] = b"\x00" * (
        parsed.romfs_table_end - parsed.romfs_table_start
    )

    # Place path strings + file payloads sequentially inside [romfs_data_start, romfs_data_end)
    cursor = parsed.romfs_data_start
    placed: List[Tuple[str, int, int]] = []  # (web_path, data_off, size)

    # First place all path strings (NUL-terminated, 4-byte aligned)
    path_offsets: List[int] = []
    for web_path, _ in overlay_files:
        pb = web_path.encode("ascii") + b"\x00"
        if cursor + len(pb) > parsed.romfs_data_end:
            raise ValueError("Overlay path strings exceed stock ROMFS region")
        path_offsets.append(cursor)
        ecos[cursor : cursor + len(pb)] = pb
        cursor = (cursor + len(pb) + 3) & ~3

    # Next place all file payloads (4-byte aligned, trailing NUL guard byte)
    for idx, (web_path, payload) in enumerate(overlay_files):
        sz = len(payload)
        if cursor + sz + 1 > parsed.romfs_data_end:
            raise ValueError(f"Overlay exceeds stock ROMFS capacity ({data_capacity:,} bytes)")
        data_off = cursor
        ecos[data_off : data_off + sz] = payload
        cursor = (data_off + sz + 1 + 3) & ~3

        # Write websRomPageIndex struct: { char *path, uchar *page, int size, int pos=0 }
        entry_off = parsed.romfs_table_start + idx * 16
        struct.pack_into(
            ">IIII",
            ecos,
            entry_off,
            ECOS_LOAD_BASE + path_offsets[idx],
            ECOS_LOAD_BASE + data_off,
            sz,
            0,
        )
        placed.append((web_path, data_off, sz))

    # Sanity check: NO byte outside ROMFS table, ROMFS data, or the 20-byte domain slot changed!
    for seg_start, seg_end in [
        (0, parsed.romfs_table_start),
        (parsed.romfs_table_end, parsed.romfs_data_start),
        (parsed.romfs_data_end, len(ecos)),
    ]:
        if ecos[seg_start:seg_end] != base_ecos[seg_start:seg_end]:
            raise RuntimeError(f"Invariant violation: bytes changed in protected range 0x{seg_start:x}..0x{seg_end:x}")

    return bytes(ecos), placed, domain_off


def verify_cross_build_stub_reloc(stock_a: pathlib.Path, stock_b: pathlib.Path) -> None:
    pa = parse_input_firmware(stock_a.read_bytes())
    pb = parse_input_firmware(stock_b.read_bytes())
    rebuilt_b_stub = relocate_stub(pa.stub, pb.old_bss_va, pb.old_lzma_end_va)
    if rebuilt_b_stub != pb.stub:
        diffs = sum(1 for x, y in zip(rebuilt_b_stub, pb.stub) if x != y)
        raise RuntimeError(f"Cross-build stub relocation failed: {diffs} differing bytes")
    print(
        f"[PASS] Cross-build MIPS stub relocation proof: {stock_a.name} -> {stock_b.name} "
        f"reproduced all {len(pb.stub):,} bytes with 0 byte diffs!"
    )


def write_size_report(
    report_path: pathlib.Path,
    input_path: pathlib.Path,
    output_path: pathlib.Path,
    parsed: ParsedImage,
    placed: List[Tuple[str, int, int]],
    stats: Dict[str, int],
    out_sha256: str,
) -> None:
    stock_romfs_total = sum(e.size for e in parsed.romfs_entries)
    new_romfs_total = sum(sz for _, _, sz in placed)
    ecos_core_uncomp = parsed.uncomp_size - (parsed.romfs_data_end - parsed.romfs_data_start)
    saved_flash = parsed.orig_body_len - stats["cs6c_body_bytes"]
    saved_romfs_uncomp = stock_romfs_total - new_romfs_total

    # Group stock ROMFS by top folder
    stock_by_dir: Dict[str, int] = {}
    for e in parsed.romfs_entries:
        top = e.path.split("/")[1] if "/" in e.path[1:] else "(root html/ico)"
        stock_by_dir[top] = stock_by_dir.get(top, 0) + e.size

    lines = [
        "# Size Report — Tenda F6 Minimal OS (1 MiB SPI Flash / 8 MiB SDRAM)",
        "",
        "> Created by **Ruhul Amin Bokshi**",
        "",
        "## 1. Flash Partition Budget (H25S80 — 1,048,576 bytes / 1,024.00 KiB)",
        "",
        "| Region | Offset Range | Size | Status |",
        "|---|---|---:|---|",
        "| Realtek Bootcode + HW RF Calibration (`HW_WLAN0_*`) | `0x000000` – `0x007FFF` | 32.00 KiB (32,768 B) | Preserved untouched |",
        f"| **Minimal OS Firmware (`cs6c` burn region)** | `0x{stats['burn_addr']:06X}` – `0x{stats['burn_end']-1:06X}` | **{stats['cs6c_body_bytes']/1024:.2f} KiB ({stats['cs6c_body_bytes']:,} B)** | **FITS (within 928 KiB safety ceiling)** |",
        f"| Free flash margin before top 64 KiB NVRAM ceiling (`0x0F0000`) | `0x{stats['burn_end']:06X}` – `0x0EFFFF` | **{stats['free_before_nvram_bytes']/1024:.2f} KiB ({stats['free_before_nvram_bytes']:,} B)** | Headroom |",
        "| Top 64 KiB Reserved (`nvram` / `envram` / `snvram` config) | `0x0F0000` – `0x0FFFFF` | 64.00 KiB (65,536 B) | Preserved untouched |",
        "",
        "## 2. Stock vs. Minimal OS Comparison",
        "",
        f"- **Base stock binary**: `{input_path.name}`",
        f"- **Output image**: `{output_path.name}`",
        f"- **Output SHA-256**: `{out_sha256}`",
        "",
        "| Metric | Stock Firmware | Minimal OS | Delta |",
        "|---|---:|---:|---:|",
        f"| Flashable `.bin` (`RTK0` padded to 4 KiB sector) | {parsed.orig_total_size:,} B ({parsed.orig_total_size/1024:.2f} KiB) | {stats['total_bin_bytes']:,} B ({stats['total_bin_bytes']/1024:.2f} KiB) | **-{parsed.orig_total_size - stats['total_bin_bytes']:,} B ({(parsed.orig_total_size - stats['total_bin_bytes'])/1024:.2f} KiB saved)** |",
        f"| Burned `cs6c` payload (`burnAddr=0x8000`) | {parsed.orig_body_len:,} B ({parsed.orig_body_len/1024:.2f} KiB) | {stats['cs6c_body_bytes']:,} B ({stats['cs6c_body_bytes']/1024:.2f} KiB) | **-{saved_flash:,} B ({saved_flash/1024:.2f} KiB saved)** |",
        f"| MIPS LZMA decompressor stub | {stats['stub_bytes']:,} B | {stats['stub_bytes']:,} B | 0 B (relocated) |",
        f"| LZMA compressed eCos + UI stream | {parsed.lzma_stream_len:,} B ({parsed.lzma_stream_len/1024:.2f} KiB) | {stats['lzma_bytes']:,} B ({stats['lzma_bytes']/1024:.2f} KiB) | **-{parsed.lzma_stream_len - stats['lzma_bytes']:,} B** |",
        f"| Embedded Web UI (uncompressed ROMFS) | {stock_romfs_total:,} B ({stock_romfs_total/1024:.2f} KiB, {len(parsed.romfs_entries)} files) | {new_romfs_total:,} B ({new_romfs_total/1024:.2f} KiB, {len(placed)} files) | **-{saved_romfs_uncomp:,} B (-{(saved_romfs_uncomp/stock_romfs_total)*100:.1f}%)** |",
        f"| eCos 3.0 kernel + TCP/IP + `rtl8192cd` (8192ER) + GoAhead (uncompressed) | {ecos_core_uncomp:,} B ({ecos_core_uncomp/1024:.2f} KiB) | {ecos_core_uncomp:,} B ({ecos_core_uncomp/1024:.2f} KiB) | 0 B (byte-for-byte invariant) |",
        "",
        "## 3. Stock Web UI Breakdown Removed",
        "",
        "| Stock Directory | Uncompressed Size |",
        "|---|---:|",
    ]
    for folder, sz in sorted(stock_by_dir.items(), key=lambda kv: -kv[1]):
        lines.append(f"| `{folder}` | {sz:,} B ({sz/1024:.2f} KiB) |")

    lines += [
        "",
        "## 4. Minimal OS Custom Web UI (`/overlay/www`) Breakdown",
        "",
        "| Web Path | Uncompressed Size | ROMFS Offset |",
        "|---|---:|---|",
    ]
    for web_path, doff, sz in placed:
        lines.append(f"| `{web_path}` | {sz:,} B ({sz/1024:.2f} KiB) | `0x{doff:06X}` |")
    lines += [
        f"| **Total Minimal UI ({len(placed)} files)** | **{new_romfs_total:,} B ({new_romfs_total/1024:.2f} KiB)** | — |",
        "",
        "## 5. Why Linux Could Not Fit (Reference Ceiling)",
        "",
        "- Realtek's smallest official `RTL8196E + RTL8192ER` Linux 2.6.30 SDK config (`AskeyDB40/RTL8197_3411D_2`, `boards/rtl8196e/config.linux-2.6.30.RTL8196E_92E_GW_16M`) sets `CONFIG_RTL_FLASH_SIZE=0x200000` (2 MiB) and `CONFIG_RTL_ROOT_IMAGE_OFFSET=0x100000` (1 MiB) — meaning the compressed Linux kernel + `rtl8192cd` driver alone fills 1 MiB with 0 bytes left for rootfs, and requires ≥16 MiB RAM.",
        "- By keeping the verified eCos 3.0 RTOS + `rtl8192cd` (RTL8192ER) + Hardware NAT core and replacing 100% of Tenda's bloated ReasyUI frontend in-place, this firmware fits comfortably inside the stock 1 MiB flash (`H25S80`) and 8 MiB SDRAM (`M12L64164A-5T`) with zero hardware modifications.",
    ]
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> int:
    ap = argparse.ArgumentParser(description="Build Tenda F6 Minimal OS (1 MiB / 8 MiB eCos)")
    ap.add_argument("--input", required=True, type=pathlib.Path, help="Stock Tenda RTK0 .bin or 1 MiB SPI flash dump")
    ap.add_argument("--overlay", required=True, type=pathlib.Path, help="Minimal web UI overlay directory")
    ap.add_argument("--output", required=True, type=pathlib.Path, help="Output flashable .bin path")
    ap.add_argument("--tftp-output", type=pathlib.Path, help="Optional raw cs6c TFTP image output path")
    ap.add_argument("--size-report", type=pathlib.Path, help="Optional SIZE_REPORT.md output path")
    ap.add_argument("--domain", default=DEFAULT_LOGIN_DOMAIN, help="Local router login domain (default: customwifi.com, max 15 chars)")
    ap.add_argument("--verify-reloc", type=pathlib.Path, help="Optional 2nd stock .bin to prove 0-byte-diff stub relocation")
    ap.add_argument("--reproduce-stock", action="store_true", help="Reproduce untouched stock image round-trip before building")
    ap.add_argument("--keep-stub", action="store_true", help="Zero-pad LZMA to stock body length without relocating MIPS stub")
    args = ap.parse_args()

    if args.verify_reloc:
        verify_cross_build_stub_reloc(args.input, args.verify_reloc)

    raw = args.input.read_bytes()
    parsed = parse_input_firmware(raw)
    print(
        f"[INFO] Parsed {args.input.name} ({parsed.source_kind}): "
        f"burnAddr=0x{parsed.burn_addr:x}, cs6c={parsed.orig_body_len:,}B, "
        f"uncomp={parsed.uncomp_size:,}B, ROMFS={len(parsed.romfs_entries)} files "
        f"({parsed.romfs_data_end - parsed.romfs_data_start:,}B), AES_POST={parsed.has_aes_backend}"
    )

    if args.reproduce_stock:
        repro_bin, repro_stats = pack_image(parsed, parsed.ecos_bin, keep_stub=False)
        repro_parsed = parse_input_firmware(repro_bin)
        if repro_parsed.ecos_bin != parsed.ecos_bin:
            raise RuntimeError("Stock reproduction round-trip eCos binary mismatch!")
        print(
            f"[PASS] Stock functional reproduction verified: "
            f"repacked={repro_stats['total_bin_bytes']:,}B, cs6c_csum=0x0000, RTK0_CRC32=VALID, eCos_SHA256=IDENTICAL"
        )

    new_ecos, placed, domain_off = inject_overlay_romfs(parsed, args.overlay, login_domain=args.domain)
    print(f"[PASS] Patched local login domain @ 0x{domain_off:06x}: http://{args.domain}/ & http://www.{args.domain}/")
    out_bin, stats = pack_image(parsed, new_ecos, keep_stub=args.keep_stub)

    # Re-parse our own generated output to prove 100% structural validity
    recheck = parse_input_firmware(out_bin)
    if recheck.ecos_bin != new_ecos:
        raise RuntimeError("Output firmware decompression mismatch!")

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(out_bin)
    out_sha = hashlib.sha256(out_bin).hexdigest()
    sha_path = args.output.with_suffix(args.output.suffix + ".sha256")
    sha_path.write_text(f"{out_sha}  {args.output.name}\n", encoding="utf-8")

    print(
        f"[PASS] Built {args.output} ({stats['total_bin_bytes']:,} B = {stats['total_bin_bytes']/1024:.2f} KiB, "
        f"burn end 0x{stats['burn_end']:06x}, {stats['free_before_nvram_bytes']/1024:.2f} KiB headroom before 0x0F0000)"
    )
    print(f"[PASS] SHA-256: {out_sha}")

    if args.tftp_output:
        tftp_raw = out_bin[0x1C : 0x1C + 16 + stats["cs6c_body_bytes"]]
        args.tftp_output.parent.mkdir(parents=True, exist_ok=True)
        args.tftp_output.write_bytes(tftp_raw)
        tftp_sha = hashlib.sha256(tftp_raw).hexdigest()
        tftp_sha_path = args.tftp_output.with_suffix(args.tftp_output.suffix + ".sha256")
        tftp_sha_path.write_text(f"{tftp_sha}  {args.tftp_output.name}\n", encoding="utf-8")
        print(f"[PASS] Built TFTP cs6c {args.tftp_output} ({len(tftp_raw):,} B, SHA-256: {tftp_sha})")

    if args.size_report:
        write_size_report(args.size_report, args.input, args.output, parsed, placed, stats, out_sha)
        print(f"[PASS] Wrote {args.size_report}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
