#!/usr/bin/env python3
"""
Automated Offline Verification Suite for Tenda F6 Minimal OS
Created by Ruhul Amin Bokshi
"""

from __future__ import annotations

import base64
import hashlib
import http.server
import json
import pathlib
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import threading
import unittest
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "build"))
sys.path.insert(0, str(ROOT / "tests"))

import build_minimal_os as bmo  # noqa: E402
import mock_ecos_server as mock_srv  # noqa: E402

STOCK_F3V3 = ROOT / "stock_fw" / "US_F3V3.0re_V12.01.01.63_multi_TDE01.bin"
STOCK_F6V5 = ROOT / "stock_fw" / "US_F6V5.0re_V12.02.02.77_multi_TDE01.bin"
OUT_BIN = ROOT / "out" / "tenda-f6-minimal-os.bin"
OUT_SHA = ROOT / "out" / "tenda-f6-minimal-os.bin.sha256"
OVERLAY = ROOT / "overlay" / "www"


class TestTendaF6MinimalOS(unittest.TestCase):
    def test_01_output_exists_and_sha256_matches(self):
        self.assertTrue(OUT_BIN.exists(), "Built firmware image missing")
        self.assertTrue(OUT_SHA.exists(), "SHA-256 file missing")
        recorded = OUT_SHA.read_text(encoding="utf-8").strip().split()[0]
        actual = hashlib.sha256(OUT_BIN.read_bytes()).hexdigest()
        self.assertEqual(recorded, actual)

    @unittest.skipUnless(STOCK_F3V3.exists(), "stock_fw image not in repo; place official stock .bin in stock_fw/ to run")
    def test_02_headers_checksums_and_flash_budget(self):
        raw = OUT_BIN.read_bytes()
        self.assertEqual(raw[:4], b"RTK0")
        self.assertEqual(len(raw) % 0x1000, 0, "Output must be 4 KiB SPI sector aligned")
        parsed = bmo.parse_input_firmware(raw)
        self.assertEqual(parsed.start_addr, 0x80500000)
        self.assertEqual(parsed.burn_addr, 0x00008000)
        burn_end = parsed.burn_addr + parsed.orig_body_len
        self.assertLessEqual(burn_end, bmo.MAX_FIRMWARE_END_ADDR, "Firmware exceeds 928 KiB safety ceiling!")
        self.assertLess(len(raw), STOCK_F3V3.stat().st_size, "Minimal OS must be smaller than stock!")

    def test_03_cross_build_mips_stub_relocation_zero_diffs(self):
        if STOCK_F3V3.exists() and STOCK_F6V5.exists():
            bmo.verify_cross_build_stub_reloc(STOCK_F3V3, STOCK_F6V5)
            bmo.verify_cross_build_stub_reloc(STOCK_F6V5, STOCK_F3V3)

    @unittest.skipUnless(STOCK_F3V3.exists(), "stock_fw image not in repo; place official stock .bin in stock_fw/ to run")
    def test_04_ecos_kernel_driver_invariance(self):
        stock = bmo.parse_input_firmware(STOCK_F3V3.read_bytes())
        built = bmo.parse_input_firmware(OUT_BIN.read_bytes())
        self.assertEqual(len(built.ecos_bin), len(stock.ecos_bin), "Uncompressed eCos size shifted!")
        # Verify the login domain & upstream 'router' hostname patches and prove EVERY OTHER BYTE outside ROMFS is untouched
        expected_base, domain_off = bmo.patch_login_domain(stock.ecos_bin, bmo.DEFAULT_LOGIN_DOMAIN)
        expected_base = bmo.patch_upstream_hostname_customizable(expected_base)
        expected_base = bmo.patch_dns_upstream_port_5353(expected_base)
        blob = bmo.factory_defaults_blob()
        expected_base = bmo.patch_factory_defaults(
            expected_base, bmo.ECOS_LOAD_BASE + stock.romfs_data_end - len(blob))
        self.assertEqual(
            built.ecos_bin[domain_off : domain_off + 20],
            b"www.customwifi.com\x00\x00",
            "Login domain slot must contain www.customwifi.com\\x00\\x00",
        )
        self.assertEqual(built.ecos_bin[: stock.romfs_table_start], expected_base[: stock.romfs_table_start])
        self.assertEqual(
            built.ecos_bin[stock.romfs_table_end : stock.romfs_data_start],
            expected_base[stock.romfs_table_end : stock.romfs_data_start],
        )
        self.assertEqual(built.ecos_bin[stock.romfs_data_end :], expected_base[stock.romfs_data_end :])

    def test_05_romfs_entries_required_redirects_and_credit(self):
        built = bmo.parse_input_firmware(OUT_BIN.read_bytes())
        paths = {e.path: built.ecos_bin[e.data_off : e.data_off + e.size] for e in built.romfs_entries}
        required = [
            "/index.html", "/login.html", "/quickset.html",
            "/loginerror.html", "/loginsuccess.html",
            "/network-diagnose.html", "/redirect_set_wlsec.asp",
            "/app.js", "/crypto.js", "/style.css", "/favicon.ico",
            "/manifest.json", "/icon.png", "/sw.js",
        ]
        for req in required:
            self.assertIn(req, paths, f"Missing required C-redirect/UI file {req}")
            self.assertGreater(len(paths[req]), 0)
        for html in ("/index.html", "/login.html", "/quickset.html"):
            self.assertIn(b"Created by Ruhul Amin Bokshi", paths[html])
            self.assertIn(b"http://customwifi.com/", paths[html])
            self.assertNotIn(b"__LOGIN_DOMAIN__", paths[html])
        # Verify AES flag & login domain were resolved cleanly
        self.assertIn(b"var AES_ENABLED = true;", paths["/crypto.js"])
        self.assertNotIn(b"__TENDA_AES_ENABLED__", paths["/crypto.js"])
        self.assertIn(b'"customwifi.com"', paths["/app.js"])
        self.assertNotIn(b"__LOGIN_DOMAIN__", paths["/app.js"])
        manifest = json.loads(paths["/manifest.json"].decode("utf-8"))
        self.assertEqual(manifest["short_name"], "CustomWiFi")
        sizes = {ic["sizes"] for ic in manifest["icons"]}
        self.assertEqual(sizes, {"192x192"})
        self.assertTrue(paths["/icon.png"].startswith(b"\x89PNG\r\n\x1a\n"))

    def test_06_no_unsafe_innerhtml_eval_or_inline_styles_in_ui(self):
        for p in OVERLAY.rglob("*"):
            if p.suffix in (".js", ".html"):
                txt = p.read_text(encoding="utf-8")
                code_only = re.sub(r"/\*[\s\S]*?\*/", "", txt) if p.suffix == ".js" else txt
                self.assertNotIn("innerHTML", code_only, f"Unsafe innerHTML found in {p.name}")
                self.assertNotRegex(code_only, r"\beval\s*\(", f"Unsafe eval() found in {p.name}")
                if p.suffix == ".html":
                    markup_only = re.sub(r"<script[\s\S]*?</script>", "", txt, flags=re.IGNORECASE)
                    self.assertNotRegex(markup_only, r"\bon(?:click|submit|change|input)\s*=", f"Inline event handler in {p.name}")
        idx_html = (OVERLAY / "index.html").read_text(encoding="utf-8")
        self.assertNotRegex(idx_html, r'\bstyle\s*=', "Inline style= must not appear in index.html")
        self.assertIn('role="tablist"', idx_html)
        self.assertIn('role="tabpanel"', idx_html)
        self.assertIn('<template id="tpl-stat">', idx_html)
        self.assertIn('value="medium"', idx_html)
        self.assertIn('id="wf-ch" disabled', idx_html)
        self.assertIn('id="btn-upg" type="button" class="btn danger"', idx_html)
        app_js = (OVERLAY / "app.js").read_text(encoding="utf-8")
        self.assertNotRegex(app_js, r"\bconfirm\s*\(", "Use in-page modal instead of window.confirm()")

    @unittest.skipUnless(STOCK_F3V3.exists(), "stock_fw image not in repo; place official stock .bin in stock_fw/ to run")
    def test_07_spi_dump_input_produces_identical_image(self):
        stock_raw = STOCK_F3V3.read_bytes()
        cs6c_section = stock_raw[0x1C:]
        # Build synthetic 1 MiB H25S80 SPI dump: 32 KiB fake bootcode + cs6c at 0x8000 + top 64 KiB NVRAM
        spi_dump = bytearray(b"\xff" * bmo.FLASH_TOTAL_SIZE)
        spi_dump[0:0x8000] = b"BOOT" + b"\xaa" * (0x8000 - 4)
        body_len = struct.unpack(">I", cs6c_section[12:16])[0]
        spi_dump[0x8000 : 0x8000 + 16 + body_len] = cs6c_section[: 16 + body_len]
        with tempfile.TemporaryDirectory() as td:
            dump_p = pathlib.Path(td) / "spi_1mb_dump.bin"
            out_p = pathlib.Path(td) / "from_dump.bin"
            dump_p.write_bytes(bytes(spi_dump))
            parsed_dump = bmo.parse_input_firmware(dump_p.read_bytes())
            self.assertEqual(parsed_dump.source_kind, "spi_dump")
            new_ecos, _, _ = bmo.inject_overlay_romfs(parsed_dump, OVERLAY, dns_upstream_port_5353=True)
            rebuilt, _ = bmo.pack_image(parsed_dump, new_ecos)
            self.assertEqual(rebuilt, OUT_BIN.read_bytes(), "SPI dump build must match RTK0 build byte-for-byte!")

    @unittest.skipUnless(STOCK_F3V3.exists(), "stock_fw image not in repo; place official stock .bin in stock_fw/ to run")
    def test_08_over_budget_partition_guard(self):
        stock = bmo.parse_input_firmware(STOCK_F3V3.read_bytes())
        # Temporarily lower ceiling below compressed output size to prove guard aborts
        orig_max = bmo.MAX_FIRMWARE_END_ADDR
        try:
            bmo.MAX_FIRMWARE_END_ADDR = 0x050000
            with self.assertRaises(ValueError) as ctx:
                bmo.pack_image(stock, stock.ecos_bin)
            self.assertIn("OVER FLASH BUDGET", str(ctx.exception))
        finally:
            bmo.MAX_FIRMWARE_END_ADDR = orig_max

    def test_09_js_crypto_matches_python_backend_if_node_available(self):
        node = shutil.which("node")
        if not node:
            self.skipTest("Node.js not installed on host")
        crypto_js = (OVERLAY / "crypto.js").read_text(encoding="utf-8")
        salt = "0123456789abcdef0123456789abcdef"
        script = (
            crypto_js
            + "\nconst salt = '0123456789abcdef0123456789abcdef';\n"
            + "const b64 = MinCrypto.encodeBase64Utf8('admin1234');\n"
            + "const md5 = MinCrypto.hexMd5(b64 + salt);\n"
            + "const wireStatic = MinCrypto.encryptWire('module1=wanBasicCfg&wanType=pppoe');\n"
            + "MinCrypto.setRandom(salt);\n"
            + "const wireLogin = MinCrypto.encryptWire('password=' + md5);\n"
            + "console.log(JSON.stringify({b64, md5, wireStatic, wireLogin}));\n"
        )
        res = subprocess.run([node, "-e", script], capture_output=True, text=True, check=True)
        out = json.loads(res.stdout.strip())
        exp_b64 = base64.b64encode(b"admin1234").decode("ascii")
        exp_md5 = hashlib.md5((exp_b64 + salt).encode("utf-8")).hexdigest()
        self.assertEqual(out["b64"], exp_b64)
        self.assertEqual(out["md5"], exp_md5)
        self.assertEqual(mock_srv.aes_cbc_decrypt_wire(out["wireStatic"], None), "module1=wanBasicCfg&wanType=pppoe")
        self.assertEqual(mock_srv.aes_cbc_decrypt_wire(out["wireLogin"], salt), "password=" + exp_md5)

    def test_10_mock_ecos_server_serves_extracted_romfs_and_apis(self):
        romfs = mock_srv.load_romfs_from_bin(OUT_BIN)
        srv = http.server.HTTPServer(("127.0.0.1", 0), mock_srv.make_handler(romfs))
        port = srv.server_address[1]
        th = threading.Thread(target=srv.serve_forever, daemon=True)
        th.start()
        try:
            base = f"http://127.0.0.1:{port}"
            html = urllib.request.urlopen(base + "/index.html").read().decode("utf-8")
            self.assertIn("CustomWiFi", html)
            self.assertIn("Created by Ruhul Amin Bokshi", html)

            stok = json.loads(urllib.request.urlopen(base + "/goform/getstok").read().decode("utf-8"))
            self.assertEqual(len(stok["random"]), 32)

            st = json.loads(urllib.request.urlopen(base + "/goform/getStatus").read().decode("utf-8"))
            self.assertEqual(st["systemInfo"]["statusWanGaterway"], "203.0.113.1")

            req = urllib.request.Request(
                base + "/goform/setWAN",
                data=b"module1=wanBasicCfg&wanType=pppoe&wanPPPoEUser=ispuser&wanPPPoEPwd=isppass",
                method="POST",
            )
            resp = json.loads(urllib.request.urlopen(req).read().decode("utf-8"))
            self.assertEqual(resp["errCode"], "0")
            wan = json.loads(urllib.request.urlopen(base + "/goform/getWAN").read().decode("utf-8"))
            self.assertEqual(wan["wanBasicCfg"]["wanType"], "pppoe")
            self.assertEqual(wan["wanBasicCfg"]["wanPPPoEUser"], "ispuser")

            req_cfg = urllib.request.Request(
                base + "/cgi-bin/UploadCfg",
                data=b"#Please don't change this file by hand\n@0\n",
                method="POST",
            )
            resp_cfg = json.loads(urllib.request.urlopen(req_cfg).read().decode("utf-8"))
            self.assertEqual(resp_cfg["errCode"], "100")

            # Verify speed limit setQos tab order: host\tremark\tMAC\tupLimit\tdownLimit\taccess
            qos_body = urllib.parse.urlencode({
                "module1": "qosList",
                "qosList": "phone\t\t11:22:33:44:55:66\t256\t1024\ttrue",
            }).encode("utf-8")
            resp_qos = json.loads(urllib.request.urlopen(urllib.request.Request(base + "/goform/setQos", data=qos_body, method="POST")).read().decode("utf-8"))
            self.assertEqual(resp_qos["errCode"], "0")
            qos_now = json.loads(urllib.request.urlopen(base + "/goform/getQos").read().decode("utf-8"))
            wifi_dev = [x for x in qos_now["onlineList"] if x["qosListMac"] == "11:22:33:44:55:66"][0]
            self.assertEqual(wifi_dev["qosListDownLimit"], "1024")
            self.assertEqual(wifi_dev["qosListUpLimit"], "256")
        finally:
            srv.shutdown()
            srv.server_close()

    def test_11_customwifi_dns_domain_slot_and_pointer_alignment(self):
        built = bmo.parse_input_firmware(OUT_BIN.read_bytes())
        self.assertNotIn(b"tendawifi.com", built.ecos_bin, "Old tendawifi.com string should be fully replaced")
        slot_off = built.ecos_bin.find(b"www.customwifi.com\x00\x00")
        self.assertEqual(slot_off, 0x16F55C, "Domain slot must stay at exact address 0x16F55C")
        self.assertEqual(built.ecos_bin[slot_off + 4 : slot_off + 19], b"customwifi.com\x00")
        # Client Name: wandhcpc/defaults point at "wan0_hostname" key (0x801695e8),
        # factory default value is "Unknown" (customizable, not hard-coded "router")
        self.assertEqual(built.ecos_bin[0x00D384:0x00D388], struct.pack(">I", 0x801695E8))
        self.assertEqual(built.ecos_bin[0x19BD68:0x19BD6C], struct.pack(">I", 0x801695E8))
        self.assertIn(b"Unknown\x00", built.ecos_bin)

    def test_12_android_mobile_app_xml_and_files_valid(self):
        app_root = ROOT / "mobile-app"
        xml_files = list(app_root.rglob("*.xml"))
        self.assertGreaterEqual(len(xml_files), 7)
        for xf in xml_files:
            ET.parse(xf)
        manifest_txt = (app_root / "app" / "src" / "main" / "AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn('android:usesCleartextTraffic="true"', manifest_txt)
        strings_txt = (app_root / "app" / "src" / "main" / "res" / "values" / "strings.xml").read_text(encoding="utf-8")
        self.assertIn("Created by Ruhul Amin Bokshi", strings_txt)
        # v1.4.0: real native Compose app, no WebView anywhere in main sources
        kt_root = app_root / "app" / "src" / "main" / "java"
        kt_txt = "\n".join(f.read_text(encoding="utf-8") for f in kt_root.rglob("*.kt"))
        self.assertNotIn("android.webkit.WebView", kt_txt)
        self.assertIn("setContent", kt_txt)
        self.assertIn("192.168.1.1", kt_txt)
        self.assertIn("AppPalettes", kt_txt)  # 6 selectable design themes
        for shot in ("app-login.png", "app-dashboard.png", "app-devices.png",
                     "app-wifi.png", "app-system.png", "app-themes.png"):
            self.assertTrue((ROOT / "docs" / "screenshots" / shot).exists(), shot)
        icon_png = app_root / "app" / "src" / "main" / "res" / "mipmap-xxhdpi" / "ic_launcher.png"
        self.assertTrue(icon_png.exists() and icon_png.read_bytes().startswith(b"\x89PNG\r\n\x1a\n"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
