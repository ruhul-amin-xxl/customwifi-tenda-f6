#!/usr/bin/env python3
"""LAN-save regression tests (v1.1.0): endpoint fallback, empty errCode, HTTP 403."""
import http.server, json, pathlib, sys, threading, unittest, urllib.error, urllib.parse, urllib.request
ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tests"))
import mock_ecos_server as mock_srv

class TestLanSave(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.srv = http.server.HTTPServer(("127.0.0.1", 0), mock_srv.make_handler({}))
        cls.port = cls.srv.server_address[1]
        cls.t = threading.Thread(target=cls.srv.serve_forever, daemon=True); cls.t.start()
    @classmethod
    def tearDownClass(cls): cls.srv.shutdown()
    def post(self, path, data):
        req = urllib.request.Request(f"http://127.0.0.1:{self.port}{path}",
            data=urllib.parse.urlencode(data).encode(), method="POST")
        try:
            with urllib.request.urlopen(req, timeout=5) as r:
                return r.status, json.loads(r.read() or b"{}")
        except urllib.error.HTTPError as e:
            return e.code, {}
    def test_lan_via_setsys_tools(self):
        st, body = self.post("/goform/setSysTools", {"module1":"lanCfg","lanIP":"192.168.1.1","lanMask":"255.255.255.0","dhcpEn":"true","lanDns1":"94.140.14.14","lanDns2":"94.140.15.15"})
        self.assertEqual((st, body.get("errCode")), (200, "0"))
    def test_lan_via_setnat_fallback(self):
        st, body = self.post("/goform/setNAT", {"module1":"lanCfg","lanDns1":"94.140.14.14"})
        self.assertEqual((st, body.get("errCode")), (200, "0"))
    def test_unknown_module_empty_errcode(self):
        for ep in ("/goform/setSysTools", "/goform/setNAT"):
            st, body = self.post(ep, {"module1":"unknownModule"})
            self.assertEqual((st, body.get("errCode")), (200, ""))
    def test_http_403_surfaces(self):
        st, _ = self.post("/goform/force403", {"module1":"lanCfg"})
        self.assertEqual(st, 403)
    def test_ui_static_guards(self):
        app = (ROOT/"overlay/www/app.js").read_text()
        self.assertIn('goform/setSysTools", payload', app)
        self.assertIn('goform/setNAT", payload', app)
        self.assertIn("empty response", app)
        self.assertIn("HTTP ", app)
        self.assertNotIn('lc.lanIP || "192.168.2.1"', app)
        css = (ROOT/"overlay/www/style.css").read_text()
        self.assertIn("@keyframes aurora", css)
        self.assertIn("prefers-reduced-motion", css)

if __name__ == "__main__":
    unittest.main()
