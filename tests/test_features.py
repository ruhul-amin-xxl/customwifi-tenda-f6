#!/usr/bin/env python3
"""v1.7.0 Mercusys-core lean UI tests: Basic/Advanced, control wiring, endpoints.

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

    def test_mercusys_shell_present(self):
        for el in ("mode-basic", "mode-advanced"):
            self.assertIn(el, self.ids)
        for label in ("Basic", "Advanced", "Network Map", "Guest Network", "NAT Forwarding", "Operating Mode", "Access Control", "DDNS"):
            self.assertIn(label, self.index)
        self.assertIn("setMode", self.app)
        self.assertIn("gotoFeature", self.app)
        self.assertNotIn("feature-hub", self.index)

    def test_clearer_nav_labels(self):
        for label in ("Network Map", "Internet", "Wireless", "DNS / Ad-Block",
                      "Guest Network", "Devices / QoS + DHCP",
                      "NAT Forwarding / DDNS", "Security / Parental Controls",
                      "System Tools", "wan-client-preview"):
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
            "wan-client-name",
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
            self.assertIn("v3.0.0", read(name), name)
        for name in ("index.html", "login.html", "quickset.html"):
            txt = read(name)
            self.assertIn("?v=300", txt, name)
            self.assertNotIn("?v=130", txt, name)
            self.assertNotIn("v1.3.0", txt, name)
        self.assertIn("tenda-f6-shell-v300", read("sw.js"))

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

    def test_dark_theme_css_and_linksys_palette(self):
        css = read("style.css")
        self.assertIn("[data-theme=dark]", css)
        self.assertIn("#6666cc", css)  # classic Linksys purple primary
        self.assertNotIn("#009e96", css)  # old teal primary gone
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

class TestMercusysBehaviorV180(unittest.TestCase):
    def test_quick_setup_basic_advanced_tabs(self):
        idx=read("index.html")
        for t in ('>Quick Setup</a>','id="mode-basic"','id="mode-advanced"'):
            self.assertIn(t,idx)
    def test_interactive_network_map(self):
        idx=read("index.html");app=read("app.js")
        for t in ('data-map="internet"','data-map="router"','data-map="clients"','id="map-detail"'):
            self.assertIn(t,idx)
        self.assertIn("function mapDetail",app)
    def test_quick_setup_wizard_steps(self):
        q=read("quickset.html")
        for t in ('1. Internet','2. Wireless','3. Summary','id="wz-next"','id="wz-back"','id="wz-summary"','>Finish</button>'):
            self.assertIn(t,q)


class TestFactoryDefaults(unittest.TestCase):
    def test_defaults_values(self):
        import build_minimal_os as bmo
        v = bmo.FACTORY_DEFAULT_VALUES
        self.assertEqual(v["wan0_proto"], "static")
        self.assertEqual(v["wan0_ipaddr"], "192.168.0.2")
        self.assertEqual(v["wan0_gateway"], "192.168.0.1")
        self.assertEqual(v["wan0_dns"], "94.140.14.14 94.140.15.15")
        self.assertEqual(v["lan_ipaddr"], "192.168.1.1")
        self.assertEqual(v["dhcp_start"], "192.168.1.100")
        self.assertEqual(v["dhcp_end"], "192.168.1.249")
        self.assertEqual(v["lan_lease"], "7200")  # 120 minutes
        self.assertTrue(v["restart_time"].startswith("4:00"))
        # UI mirrors the factory defaults
        idx = read("index.html")
        for s in ("192.168.0.2", "192.168.1.1", "192.168.1.249", "94.140.14.14"):
            self.assertIn(s, idx)


class TestDnsUpstreamPort5353(unittest.TestCase):
    def test_patch_sequence(self):
        import build_minimal_os as bmo
        self.assertEqual(len(bmo.DNS5353_STOCK_SEQ), len(bmo.DNS5353_PATCHED_SEQ))
        self.assertEqual((42 << 7) - 23, 5353)
        # Patched sequence must not contain the old li v0,53 and must keep
        # sin_family/sin_len/sin_port stores.
        self.assertNotIn(bytes.fromhex("6a35"), bmo.DNS5353_PATCHED_SEQ)
        for store in ("c459", "c478", "cc4d"):
            self.assertIn(bytes.fromhex(store), bmo.DNS5353_PATCHED_SEQ)

    def test_patch_applies_to_v200_bin_and_keeps_listen_53(self):
        import build_minimal_os as bmo
        base = ROOT / "out" / "tenda-f6-minimal-os-v2.0.0.bin"
        if not base.exists():
            self.skipTest("v2.0.0 base bin not present")
        ecos = bmo.parse_input_firmware(base.read_bytes()).ecos_bin
        patched = bmo.patch_dns_upstream_port_5353(ecos)
        off = bmo.DNS5353_PATCH_OFF
        self.assertEqual(patched[off:off + 38], bmo.DNS5353_PATCHED_SEQ)
        self.assertEqual(patched[0x02A67A:0x02A67C], bytes.fromhex("6d35"))  # listen li a1,53
        diffs = [i for i in range(len(ecos)) if ecos[i] != patched[i]]
        self.assertTrue(all(off <= i < off + 38 for i in diffs))


class TestClientName(unittest.TestCase):
    """Client Name: custom upstream DHCP hostname, default Unknown."""

    @classmethod
    def setUpClass(cls):
        cls.index = read("index.html")
        cls.app = read("app.js")

    def test_ui_field_default_unknown(self):
        self.assertIn('id="wan-client-name"', self.index)
        self.assertIn("Client Name", self.index)
        self.assertIn('placeholder="Unknown"', self.index)
        self.assertIn('maxlength="32"', self.index)

    def test_validation_and_save_wiring(self):
        self.assertIn(r"/^[A-Za-z0-9](?:[A-Za-z0-9-]{0,30}[A-Za-z0-9])?$/", self.app)
        self.assertIn('|| "Unknown"', self.app)
        for field in ("wanHostName", "wan_hostname"):
            self.assertIn(field, self.app)

    def test_builder_default_and_loader(self):
        import build_minimal_os as bmo
        self.assertEqual(bmo.FACTORY_DEFAULT_VALUES["wan0_hostname"], "Unknown")
        self.assertEqual(bmo.FACTORY_DEFAULT_ENTRIES["wan0_hostname"], (0x19BD68, 0x284ECC))
        # Synthetic already-'router'-patched image: loader must revert to
        # stock (reads wan0_hostname), not stay hard-coded.
        import struct
        buf = bytearray(0x285000)
        buf[0x17129B:0x1712A3] = b"\x00router\x00"
        buf[0x00D384:0x00D388] = struct.pack(">I", 0x8017169C)
        buf[0x00CFB0:0x00CFC6] = bytes.fromhex("b2f565006500650067022a01b0dbb2f2650065006500")
        out = bmo.patch_upstream_hostname_customizable(bytes(buf))
        self.assertEqual(out[0x00D384:0x00D388], struct.pack(">I", 0x801695E8))
        self.assertEqual(out[0x00CFB0:0x00CFC6],
                         bytes.fromhex("b4f518009059650067022a01b0dbb4f2180090596500"))
