#!/usr/bin/env python3
"""v1.5.0 feature-complete UI tests: Feature Hub, control wiring, endpoints.

Static checks only: every listed control must exist in index.html, every
endpoint must be referenced by app.js/index.html, and every hub tile must
point at a real tab + anchor. No fake controls (ping test / NTP server have
no firmware endpoint and must stay labelled unavailable).
"""
from __future__ import annotations

import pathlib
import re
import sys
import unittest

ROOT = pathlib.Path(__file__).resolve().parent.parent
WWW = ROOT / "overlay" / "www"
sys.path.insert(0, str(ROOT / "build"))


def read(name: str) -> str:
    return (WWW / name).read_text(encoding="utf-8")


class TestFeatureHub(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.index = read("index.html")
        cls.app = read("app.js")
        cls.ids = set(re.findall(r'id="([^"]+)"', cls.index))

    def test_hub_shell_present(self):
        for el in ("feature-hub", "hub-search", "hub-grid", "hub-empty"):
            self.assertIn(el, self.ids)
        self.assertIn("All Settings", self.index)
        self.assertIn("renderHub", self.app)
        self.assertIn("gotoFeature", self.app)
        self.assertIn('$("hub-search").oninput = renderHub', self.app)

    def test_every_hub_tile_targets_real_tab_and_anchor(self):
        block = re.search(r"var FEATURES = \[(.*?)\];", self.app, re.S)
        self.assertIsNotNone(block, "FEATURES array missing")
        tiles = re.findall(r'"([^"]+)"', block.group(1))
        self.assertGreaterEqual(len(tiles), 20)
        tabs = {"status", "devices", "wan", "wifi", "system", "quickset"}
        titles = []
        for tile in tiles:
            parts = tile.split("|")
            self.assertEqual(len(parts), 4, tile)
            tab, anchor, title, _desc = parts
            self.assertIn(tab, tabs, tile)
            titles.append(title)
            if tab == "quickset":
                self.assertEqual(anchor, "./quickset.html")
            else:
                self.assertIn(anchor, self.ids, f"hub anchor missing: {tile}")
        joined = " ".join(titles)
        for needle in ("Speed Limits", "Static IP", "Blocked", "Internet (WAN)",
                       "Port Forwarding", "UPnP", "DDNS", "Wi-Fi Name",
                       "Guest Wi-Fi", "WPS", "Wi-Fi Schedule", "Operating Mode",
                       "LAN, DHCP & DNS", "Admin Password", "MAC Filter",
                       "Parental", "Time Zone", "System Log", "Backup",
                       "Firmware", "Quick Setup"):
            self.assertIn(needle, joined)

    def test_clearer_nav_labels(self):
        for label in ("Status", "Internet", "Wireless", "LAN", "DHCP Server",
                      "Connected Devices", "Port Forwarding", "Parental Controls",
                      "Security", "System Tools"):
            self.assertIn(label, self.index)


class TestControlsWired(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.index = read("index.html")
        cls.app = read("app.js")
        cls.ids = set(re.findall(r'id="([^"]+)"', cls.index))

    def test_key_controls_present(self):
        controls = [
            # WAN PPPoE / static / DHCP / MAC clone
            "wan-type", "wan-user", "wan-pass", "wan-ip", "wan-mask", "wan-gw",
            "wan-dns1", "wan-dns2", "wan-mac-mode", "wan-mac-val", "btn-save-wan",
            # WiFi SSID/pass/channel/bandwidth/guest/WPS/schedule/power
            "wf-en", "wf-ssid", "wf-sec", "wf-pwd", "wf-hide", "wf-iso",
            "wf-mode", "wf-ch", "wf-bw", "wf-pwr", "wps-en", "btn-wps-pbc",
            "wps-pin", "wsch-en", "wsch-start", "wsch-end", "wsch-days",
            "gv-en", "gv-ssid", "gv-pwd", "btn-save-wifi",
            # operating mode / relay scan
            "rl-mode", "rl-ssid", "rl-pwd", "rl-scan-btn", "btn-save-relay",
            # LAN / DHCP / DNS + static leases
            "lan-ip", "lan-mask", "lan-dhcp", "lan-start", "lan-end",
            "lan-dns1", "lan-dns2", "btn-save-lan",
            "st-res-ip", "st-res-mac", "st-res-name", "btn-add-static",
            "btn-save-static", "static-rows",
            # clients + QoS
            "dev-rows", "dev-search", "btn-save-qos", "btn-export-dev",
            "blk-card", "blk-rows",
            # port forwarding / DMZ / UPnP / DDNS
            "pf-tpl", "pf-name", "pf-ext", "pf-ip", "pf-int", "pf-proto",
            "btn-add-pf", "btn-save-pf", "pf-rows",
            "upnp-en", "dmz-en", "dmz-ip", "btn-save-nat",
            "ddns-en", "ddns-srv", "ddns-host", "ddns-user", "ddns-pass",
            "btn-save-ddns",
            # MAC filter + ping block, parental/domain/time
            "fw-ping", "mac-mode", "mf-mac", "mf-rem", "btn-add-mf",
            "btn-mf-import", "btn-save-fw", "mac-rows",
            "pc-start", "pc-end", "pc-days", "pc-url-mode", "pc-url-in",
            "btn-add-url", "btn-save-parent", "pc-rows", "url-rows",
            # system: password, timezone/clock, syslog, backup/restore,
            # firmware upgrade, reboot, factory reset
            "sys-old-pwd", "sys-new-pwd", "sys-cfm-pwd", "btn-save-pwd",
            "tz-sel", "sys-clock", "sched-reboot", "btn-save-time",
            "btn-load-log", "syslog-out", "sec-syslog",
            "fw-file", "cfg-file", "btn-upg", "btn-restore-cfg",
            "btn-reboot", "btn-reset",
        ]
        for cid in controls:
            self.assertIn(cid, self.ids, f"control missing: {cid}")

    def test_endpoints_referenced(self):
        both = self.app + self.index
        endpoints = [
            "goform/getWAN", "goform/setWAN",
            "goform/getWifi", "goform/setWifi", "goform/setWifiWps",
            "goform/getWifiRelay", "goform/setWifiRelay",
            "goform/getSysTools", "goform/setSysTools",  # lanCfg, loginAuth, sysTime
            "goform/getNAT", "goform/setNAT",  # staticIPList, portList, dmz, upnp, ddns, macFilter, ping
            "staticIPList", "portList", "dmz", "upnp", "ddns", "macFilter",
            "goform/getQos", "goform/setQos",
            "goform/getParentControl", "goform/setParentControl",
            "goform/sysReboot", "goform/sysRestore",
            "loginAuth", "sysTime", "lanCfg",
            "/cgi-bin/DownloadCfg/RouterCfm.cfg",
            "./cgi-bin/UploadCfg",
            "./cgi-bin/upgrade",
            "/cgi-bin/DownloadSyslog/RouterSystem.log",
        ]
        for ep in endpoints:
            self.assertIn(ep, both, f"endpoint not wired: {ep}")

    def test_every_js_id_reference_exists(self):
        refs = set(re.findall(r'\$\("([^"]+)"\)', self.app))
        self.assertEqual(sorted(refs - self.ids), [])

    def test_every_form_has_submit_wiring(self):
        for form in re.findall(r'<form id="([^"]+)"', self.index):
            self.assertIn(f'$("{form}").onsubmit', self.app, form)

    def test_wps_reports_real_result(self):
        # Regression: PBC button must not toast success on a failed reply.
        self.assertIn('String(res.errCode) === "0"', self.app)
        self.assertIn("goform/setWifiWps", self.app)

    def test_no_fake_ping_test_or_ntp_control(self):
        self.assertIn("ping test and NTP server", self.index)
        self.assertIn("no fake control is shown", self.index)
        for bad in ('id="ping-test"', 'id="ntp', "goform/ping", "ntpServer"):
            self.assertNotIn(bad, self.index + self.app)


class TestVersionAndSize(unittest.TestCase):
    def test_version_bumped_everywhere(self):
        for name in ("index.html", "login.html"):
            self.assertIn("v1.5.0", read(name), name)
        for name in ("index.html", "login.html", "quickset.html"):
            txt = read(name)
            self.assertIn("?v=150", txt, name)
            self.assertNotIn("?v=130", txt, name)
            self.assertNotIn("v1.3.0", txt, name)
        self.assertIn("tenda-f6-shell-v150", read("sw.js"))

    def test_overlay_fits_v120_base_romfs_capacity(self):
        base = ROOT / "out" / "tenda-f6-minimal-os-v1.2.0.bin"
        if not base.exists():
            self.skipTest("v1.2.0 base bin not present")
        import build_minimal_os as bmo
        parsed = bmo.parse_input_firmware(base.read_bytes())
        capacity = parsed.romfs_data_end - parsed.romfs_data_start
        # Mirror builder placement: path strings first, then payloads,
        # each 4-byte aligned with a trailing NUL guard byte.
        cursor = 0
        files = sorted(p for p in WWW.rglob("*") if p.is_file())
        for p in files:
            rel = "/" + p.relative_to(WWW).as_posix()
            cursor = (cursor + len(rel) + 1 + 3) & ~3
        for p in files:
            data = p.read_bytes()
            if p.suffix in (".js", ".html", ".json"):
                data = data.replace(b"/*__TENDA_AES_ENABLED__*/true", b"true")
                data = data.replace(b"__LOGIN_DOMAIN__", b"customwifi.com")
            cursor = (cursor + len(data) + 1 + 3) & ~3
        self.assertLessEqual(cursor, capacity,
                             f"overlay needs {cursor} B, ROMFS capacity {capacity} B")


if __name__ == "__main__":
    unittest.main(verbosity=2)


class TestNightModeAndTealTheme(unittest.TestCase):
    def test_night_mode_toggle_wired_and_persisted(self):
        index = read("index.html")
        self.assertIn('id="btn-theme"', index)
        self.assertIn('id="btn-theme-mob"', index)
        app = read("app.js")
        self.assertIn("cw-theme", app)
        self.assertIn("data-theme", app)
        self.assertIn("localStorage", app)
        login = read("login.html")
        self.assertIn('id="btn-theme"', login)
        self.assertIn("cw-theme", login)

    def test_dark_theme_css_and_teal_palette(self):
        css = read("style.css")
        self.assertIn("[data-theme=dark]", css)
        self.assertIn("#0091da", css)  # standard-router blue primary
        self.assertIn("#172636", css)  # navy sidebar
        self.assertIn("nav-goto", read("index.html"))
        self.assertNotIn("#e4002b", css)  # old crimson primary gone


class TestBridgeExposureWarning(unittest.TestCase):
    """Bridge/AP mode exposes clients to main router: warning + fix must show for both."""
    @classmethod
    def setUpClass(cls):
        cls.index = read("index.html")
        cls.app = read("app.js")
        cls.quick = read("quickset.html")

    def test_promo_shows_for_both_bridge_modes(self):
        self.assertIn('setHidden($("stealth-promo-bar"), !isBridge)', self.app)
        self.assertIn('setHidden($("btn-switch-wisp"), !isBridge)', self.app)
        self.assertNotIn('relayMode !== "client+ap"', self.app)

    def test_wired_ap_fix_is_standard_wan_router(self):
        self.assertIn('wifiRelayType: "disabled"', self.app)
        self.assertIn("WAN port", self.app)

    def test_quickset_labels_exposure(self):
        self.assertIn("Main Router Sees All Devices", self.quick)
