#!/usr/bin/env python3
"""
Mock Tenda eCos GoAhead HTTP Server serving files DIRECTLY from the built firmware .bin ROMFS.
Implements verified /goform/* JSON endpoints and Tenda src/aes_cbc.c __enc= AES-128-CBC decryption.
Created by Ruhul Amin Bokshi
"""

from __future__ import annotations

import base64
import hashlib
import http.server
import json
import mimetypes
import pathlib
import sys
import urllib.parse
from typing import Dict

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "build"))
import build_minimal_os as bmo  # noqa: E402

AES_KEY = b"AbDu2ZdTFut6eQ7f"

# Pure-Python AES-128-CBC decryption (stdlib only, no pycryptodome dependency)
SBOX = [
    99,124,119,123,242,107,111,197,48,1,103,43,254,215,171,118,202,130,201,125,250,89,71,240,173,212,162,175,156,164,114,192,
    183,253,147,38,54,63,247,204,52,165,229,241,113,216,49,21,4,199,35,195,24,150,5,154,7,18,128,226,235,39,178,117,
    9,131,44,26,27,110,90,160,82,59,214,179,41,227,47,132,83,209,0,237,32,252,177,91,106,203,190,57,74,76,88,207,
    208,239,170,251,67,77,51,133,69,249,2,127,80,60,159,168,81,163,64,143,146,157,56,245,188,182,218,33,16,255,243,210,
    205,12,19,236,95,151,68,23,196,167,126,61,100,93,25,115,96,129,79,220,34,42,144,136,70,238,184,20,222,94,11,219,
    224,50,58,10,73,6,36,92,194,211,172,98,145,149,228,121,231,200,55,109,141,213,78,169,108,86,244,234,101,122,174,8,
    186,120,37,46,28,166,180,198,232,221,116,31,75,189,139,138,112,62,181,102,72,3,246,14,97,53,87,185,134,193,29,158,
    225,248,152,17,105,217,142,148,155,30,135,233,206,85,40,223,140,161,137,13,191,230,66,104,65,153,45,15,176,84,187,22,
]
INV_SBOX = [0] * 256
for _i, _v in enumerate(SBOX):
    INV_SBOX[_v] = _i
RCON = [0, 1, 2, 4, 8, 16, 32, 64, 128, 27, 54]


def _gmul(a: int, b: int) -> int:
    r = 0
    for _ in range(8):
        if b & 1:
            r ^= a
        hi = a & 0x80
        a = (a << 1) & 0xFF
        if hi:
            a ^= 0x1B
        b >>= 1
    return r


def _expand_key(key: bytes) -> list[int]:
    w = list(key) + [0] * 160
    for i in range(4, 44):
        t0, t1, t2, t3 = w[(i - 1) * 4 : i * 4]
        if i % 4 == 0:
            t0, t1, t2, t3 = SBOX[t1] ^ RCON[i // 4], SBOX[t2], SBOX[t3], SBOX[t0]
        w[i * 4] = w[(i - 4) * 4] ^ t0
        w[i * 4 + 1] = w[(i - 4) * 4 + 1] ^ t1
        w[i * 4 + 2] = w[(i - 4) * 4 + 2] ^ t2
        w[i * 4 + 3] = w[(i - 4) * 4 + 3] ^ t3
    return w


def _dec_block(rk: list[int], blk: bytes) -> bytes:
    s = list(blk)
    for i in range(16):
        s[i] ^= rk[160 + i]
    for r in range(9, -1, -1):
        # InvShiftRows
        s[1], s[5], s[9], s[13] = s[13], s[1], s[5], s[9]
        s[2], s[6], s[10], s[14] = s[10], s[14], s[2], s[6]
        s[3], s[7], s[11], s[15] = s[7], s[11], s[15], s[3]
        # InvSubBytes
        s = [INV_SBOX[x] for x in s]
        # AddRoundKey
        for i in range(16):
            s[i] ^= rk[r * 16 + i]
        if r > 0:
            # InvMixColumns
            for c in range(4):
                o = c * 4
                a0, a1, a2, a3 = s[o : o + 4]
                s[o] = _gmul(a0, 14) ^ _gmul(a1, 11) ^ _gmul(a2, 13) ^ _gmul(a3, 9)
                s[o + 1] = _gmul(a0, 9) ^ _gmul(a1, 14) ^ _gmul(a2, 11) ^ _gmul(a3, 13)
                s[o + 2] = _gmul(a0, 13) ^ _gmul(a1, 9) ^ _gmul(a2, 14) ^ _gmul(a3, 11)
                s[o + 3] = _gmul(a0, 11) ^ _gmul(a1, 13) ^ _gmul(a2, 9) ^ _gmul(a3, 14)
    return bytes(s)


def aes_cbc_decrypt_wire(b64_wire: str, random_hex32: str | None = None) -> str:
    raw = base64.b64decode(b64_wire)
    if len(raw) < 32 or len(raw) % 16 != 0:
        raise ValueError("Invalid AES wire payload length")
    key = AES_KEY
    if random_hex32 and len(random_hex32) == 32:
        rb = bytes.fromhex(random_hex32)
        key = bytes(a ^ b for a, b in zip(AES_KEY, rb))
    rk = _expand_key(key)
    iv = raw[:16]
    prev = iv
    out = bytearray()
    for off in range(16, len(raw), 16):
        ct = raw[off : off + 16]
        pt = _dec_block(rk, ct)
        out.extend(a ^ b for a, b in zip(pt, prev))
        prev = ct
    pad = out[-1]
    if pad < 1 or pad > 16 or out[-pad:] != bytes([pad]) * pad:
        raise ValueError("Invalid PKCS7 padding")
    return bytes(out[:-pad]).decode("utf-8")


def load_romfs_from_bin(bin_path: pathlib.Path) -> Dict[str, bytes]:
    parsed = bmo.parse_input_firmware(bin_path.read_bytes())
    return {e.path: parsed.ecos_bin[e.data_off : e.data_off + e.size] for e in parsed.romfs_entries}


def make_handler(romfs: Dict[str, bytes]):
    state = {
        "salt": "0123456789abcdef0123456789abcdef",
        "admin_pwd": "admin1234",
        "authed": False,
        "wanType": "dhcp",
        "wanPPPoEUser": "",
        "wanPPPoEPwd": "",
        "wanMTU": "1492", "wanHostName": "Unknown",
        "wifiEn": "true",
        "wifiSSID": "TendaF6_Minimal",
        "wifiSecurityMode": "wpa2-psk",
        "wifiPwd": "12345678",
        "multiWifiEnable": "0",
        "multiWifiSSID": "TendaF6_Guest",
        "multiWifiPwd": "",
        "wifiRelayType": "disabled",
        "lanIP": "192.168.0.1",
        "lanMask": "255.255.255.0",
        "dhcpEn": "true",
        "lanDhcpStartIP": "192.168.0.100",
        "lanDhcpEndIP": "192.168.0.200",
        "lanDns1": "1.1.1.1", "wanDns1": "", "wanDns2": "",
        "lanDns2": "8.8.8.8",
        "qosLimits": {"AA:BB:CC:DD:EE:FF": ("38528", "38528"), "11:22:33:44:55:66": ("512", "128")},
    }

    class Handler(http.server.BaseHTTPRequestHandler):
        def log_message(self, fmt, *args):
            pass

        def _send_json(self, obj, code=200):
            data = json.dumps(obj).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def _parse_post(self, use_salt=False):
            length = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(length).decode("utf-8", errors="ignore")
            form = urllib.parse.parse_qs(raw, keep_blank_values=True)
            if "__enc" in form:
                plain = aes_cbc_decrypt_wire(form["__enc"][0], state["salt"] if use_salt else None)
                form = urllib.parse.parse_qs(plain, keep_blank_values=True)
            return {k: v[0] for k, v in form.items()}

        def do_GET(self):
            p = urllib.parse.urlparse(self.path)
            path = "/index.html" if p.path == "/" else p.path
            if path == "/goform/getstok":
                return self._send_json({"random": state["salt"]})
            if path == "/goform/getHomePageInfo":
                return self._send_json({
                    "loginAuth": {"hasLoginPwd": "true"},
                    "wifiRelay": {"wifiRelayType": state["wifiRelayType"]},
                })
            if path == "/goform/getStatus":
                return self._send_json({
                    "internetStatus": {"wanConnectStatus": "1310206", "lanWanIPConflict": "false"},
                    "deviceStastics": {"statusOnlineNumber": "2", "statusDownSpeed": "245.5", "statusUpSpeed": "41.2"},
                    "systemInfo": {
                        "wanType": state["wanType"], "statusWanIP": "203.0.113.10",
                        "statusWanMask": "255.255.255.0", "statusWanGaterway": "203.0.113.1",
                        "statusWanDns1": "1.1.1.1", "statusWanDns2": "8.8.8.8",
                        "statusWanMAC": "D8:32:14:00:11:22", "lanIP": state["lanIP"],
                        "wanConnectTime": "3665", "softVersion": "V12.01.01.63_minimal",
                    },
                    "wanAdvCfg": {"macHost": "AA:BB:CC:DD:EE:FF", "macRouter": "D8:32:14:00:11:22"},
                    "wifiRelay": {"wifiRelayType": state["wifiRelayType"]},
                })
            if path == "/goform/getWAN":
                return self._send_json({
                    "lanCfg": {"lanIP": state["lanIP"], "lanMask": state["lanMask"]},
                    "wanBasicCfg": {
                        "wanType": state["wanType"], "wanPPPoEUser": state["wanPPPoEUser"],
                        "wanPPPoEPwd": state["wanPPPoEPwd"], "wanIP": "", "wanMask": "255.255.255.0",
                        "wanGateway": "", "wanDns1": state["wanDns1"], "wanDns2": state["wanDns2"],
                    },
                    "wanAdvCfg": {
                        "wanMTU": state["wanMTU"], "wanHostName": state["wanHostName"], "macClone": "default",
                        "macRouter": "D8:32:14:00:11:22", "macHost": "AA:BB:CC:DD:EE:FF",
                        "macCurrentWan": "D8:32:14:00:11:22", "wanSpeed": "auto",
                    },
                })
            if path == "/goform/getWifi":
                return self._send_json({
                    "wifiEn": {"wifiEn": state["wifiEn"]},
                    "wifiBasicCfg": {
                        "wifiSSID": state["wifiSSID"], "wifiSecurityMode": state["wifiSecurityMode"],
                        "wifiPwd": state["wifiPwd"], "wifiHideSSID": "false",
                    },
                    "wifiAdvCfg": {"wifiMaxChannel": "11", "wifiChannel": "auto", "wifiBandwidth": "auto", "wifiChannelCurrent": "6", "wifiBandwidthCurrent": "20"},
                    "wifiPower": {"wifiPower": "high"},
                    "wifiVirSsid": {"multiWifiEnable": state["multiWifiEnable"], "multiWifiSSID": state["multiWifiSSID"], "multiWifiPwd": state["multiWifiPwd"]},
                })
            if path == "/goform/getWifiRelay":
                return self._send_json({
                    "wifiEn": {"wifiEn": state["wifiEn"]},
                    "wifiRelay": {"wifiRelayType": state["wifiRelayType"], "wifiRelaySSID": "", "wifiRelayPwd": "", "wifiRelayConnectStatus": "disconnect"},
                    "wifiScan": [{"wifiScanSSID": "UpstreamAP", "wifiScanMAC": "00:11:22:33:44:55", "wifiScanChannel": "6", "wifiScanSecurityMode": "wpa2-psk", "wifiScanSignalStrength": "-55"}],
                })
            if path == "/goform/getQos":
                lim_pc = state["qosLimits"].get("AA:BB:CC:DD:EE:FF", ("38528", "38528"))
                lim_wf = state["qosLimits"].get("11:22:33:44:55:66", ("38528", "38528"))
                return self._send_json({
                    "localhost": {"localhost": "192.168.0.100"},
                    "onlineList": [
                        {"qosListHostname": "admin-pc", "qosListRemark": "", "qosListIP": "192.168.0.100", "qosListMac": "AA:BB:CC:DD:EE:FF", "qosListConnectType": "wires", "qosListDownSpeed": "120", "qosListUpSpeed": "15", "qosListDownLimit": lim_pc[0], "qosListUpLimit": lim_pc[1], "qosListAccess": "true"},
                        {"qosListHostname": "<script>alert(1)</script>", "qosListRemark": "", "qosListIP": "192.168.0.101", "qosListMac": "11:22:33:44:55:66", "qosListConnectType": "wifi", "qosListDownSpeed": "50", "qosListUpSpeed": "10", "qosListDownLimit": lim_wf[0], "qosListUpLimit": lim_wf[1], "qosListAccess": "true"},
                    ],
                    "blackList": [],
                    "macFilter": {"curFilterMode": "deny"},
                })
            if path == "/goform/getSysTools":
                return self._send_json({
                    "loginAuth": {"hasLoginPwd": "true"},
                    "lanCfg": {k: state[k] for k in ["lanIP", "lanMask", "dhcpEn", "lanDhcpStartIP", "lanDhcpEndIP", "lanDns1", "lanDns2"]},
                    "softWare": {"softVersion": "V12.01.01.63_minimal", "autoMaintenanceEn": "true"},
                    "wifiRelay": {"wifiRelayType": state["wifiRelayType"]},
                    "sysTime": {"sysTimeZone": "51", "sysTimecurrentTime": "2026-12-08 20:00:00", "internetState": "true"},
                })
            if path == "/goform/getNAT":
                return self._send_json({
                    "staticIPList": [],
                    "portList": [],
                    "dmz": {"dmzEn": "false", "dmzHostIP": ""},
                    "upnp": {"upnpEn": "true"},
                    "ddns": {"ddnsEn": "false", "ddnsServiceName": "noip.com", "ddnsServer": "", "ddnsUser": "", "ddnsPwd": "", "ddnsStatus": "Disconnected"},
                    "ping": {"pingEn": "false"},
                    "apIsolation": {"apIsolationEn": "false"},
                    "macFilter": {"curFilterMode": "deny", "macFilterList": []},
                    "lanCfg": {k: state[k] for k in ["lanIP", "lanMask", "dhcpEn", "lanDhcpStartIP", "lanDhcpEndIP", "lanDns1", "lanDns2"]},
                })
            if path == "/goform/getParentControl":
                return self._send_json({
                    "parentCtrlList": [],
                    "parentAccessCtrl": {"parentCtrlOnlineTime": "19:00-21:00", "parentCtrlOnlineDate": "01111111", "parentCtrlURLFilterMode": "disable", "parentCtrlURL": []},
                })
            if path.startswith("/cgi-bin/DownloadSyslog/"):
                data = b"#This file shows the router's system log.\n001 2026-12-08 20:00:00 main System start\n"
                self.send_response(200)
                self.send_header("Content-Type", "text/plain; charset=utf-8")
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)
                return
            if path in romfs:
                data = romfs[path]
                ctype = mimetypes.guess_type(path)[0] or "application/octet-stream"
                self.send_response(200)
                self.send_header("Content-Type", ctype)
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)
                return
            self.send_error(404)

        def do_POST(self):
            p = urllib.parse.urlparse(self.path).path
            if p == "/cgi-bin/UploadCfg":
                length = int(self.headers.get("Content-Length", "0"))
                _ = self.rfile.read(length)
                return self._send_json({"errCode": "100"})
            if p == "/login/Auth":
                form = self._parse_post(use_salt=True)
                b64 = base64.b64encode(state["admin_pwd"].encode("utf-8")).decode("ascii")
                expected = hashlib.md5((b64 + state["salt"]).encode("utf-8")).hexdigest()
                if form.get("password") == expected:
                    state["authed"] = True
                    self.send_response(302)
                    self.send_header("Set-Cookie", "ecos_pw=mock_session; path=/")
                    self.send_header("Location", "/index.html")
                    self.end_headers()
                else:
                    self.send_response(302)
                    self.send_header("Location", "/login.html?1")
                    self.end_headers()
                return
            form = self._parse_post(use_salt=False)
            if p == "/goform/setWAN":
                state["wanType"] = form.get("wanType", state["wanType"])
                state["wanPPPoEUser"] = form.get("wanPPPoEUser", "")
                state["wanPPPoEPwd"] = form.get("wanPPPoEPwd", "")
                state["wanDns1"] = form.get("wanDns1", "")
                state["wanDns2"] = form.get("wanDns2", "")
                if form.get("wanHostName"):
                    state["wanHostName"] = form["wanHostName"]
                return self._send_json({"errCode": "0"})
            if p == "/goform/setWifi":
                for k in ["wifiEn", "wifiSSID", "wifiSecurityMode", "wifiPwd", "multiWifiEnable", "multiWifiSSID", "multiWifiPwd"]:
                    if k in form:
                        state[k] = form[k]
                return self._send_json({"errCode": "0"})
            if p == "/goform/setSysTools":
                if form.get("module1") == "unknownModule":
                    return self._send_json({"errCode": ""})
                if form.get("module1") == "wanAdvCfg" and "wanMTU" in form:
                    state["wanMTU"] = form["wanMTU"]
                if form.get("module1") == "wanAdvCfg" and form.get("wanHostName"):
                    state["wanHostName"] = form["wanHostName"]
                if form.get("module1") == "lanCfg":
                    for k in ["lanIP", "lanMask", "dhcpEn", "lanDhcpStartIP", "lanDhcpEndIP", "lanDns1", "lanDns2"]:
                        if k in form:
                            state[k] = form[k]
                return self._send_json({"errCode": "0"})
            if p == "/goform/setQos":
                for line in form.get("qosList", "").splitlines():
                    parts = line.split("\t")
                    if len(parts) >= 6:
                        # Verified net-control.js order: host \t remark \t mac \t upLimit \t downLimit \t access
                        mac, up_lim, dn_lim = parts[2].upper(), parts[3], parts[4]
                        state["qosLimits"][mac] = (dn_lim, up_lim)
                return self._send_json({"errCode": "0"})
            if p == "/goform/force403":
                return self.send_error(403)
            if p in ("/goform/setMacClone", "/goform/loginOut", "/goform/setNAT", "/goform/setParentControl", "/goform/setWifiWps"):
                if form.get("module1") == "unknownModule":
                    return self._send_json({"errCode": ""})
                if p == "/goform/setNAT" and form.get("module1") == "lanCfg":
                    for k in ["lanIP", "lanMask", "dhcpEn", "lanDhcpStartIP", "lanDhcpEndIP", "lanDns1", "lanDns2"]:
                        if k in form:
                            state[k] = form[k]
                return self._send_json({"errCode": "0"})
            if p in ("/goform/setWifiRelay", "/goform/sysReboot", "/goform/sysRestore"):
                return self._send_json({"errCode": "100"})
            self.send_error(404)

    return Handler


if __name__ == "__main__":
    bin_path = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "out" / "tenda-f6-minimal-os.bin"
    port = int(sys.argv[2]) if len(sys.argv) > 2 else 8088
    romfs = load_romfs_from_bin(bin_path)
    srv = http.server.HTTPServer(("127.0.0.1", port), make_handler(romfs))
    print(f"Serving {len(romfs)} ROMFS files from {bin_path.name} on http://127.0.0.1:{port}/")
    srv.serve_forever()
