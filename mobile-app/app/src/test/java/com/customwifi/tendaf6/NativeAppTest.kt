package com.customwifi.tendaf6

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class NativeAppTest {

    @Test
    fun loginHash_matchesStockFormula() {
        // md5(base64("admin1234") + salt), salt from the mock router
        val salt = "0123456789abcdef0123456789abcdef"
        val expected = TendaCrypto.hexMd5(
            Base64.getEncoder().encodeToString("admin1234".toByteArray()) + salt
        )
        assertEquals(expected, TendaCrypto.loginPasswordHash("admin1234", salt))
        assertEquals(32, expected.length)
    }

    @Test
    fun encryptWire_roundTripsWithSaltKey() {
        val salt = "0123456789abcdef0123456789abcdef"
        val iv = ByteArray(16) { it.toByte() }
        val wire = TendaCrypto.encryptWireWithIv("password=abc123", salt, iv)
        val raw = Base64.getDecoder().decode(wire)
        assertEquals(32, raw.size) // IV + one AES block
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(TendaCrypto.deriveKey(salt), "AES"),
            IvParameterSpec(raw.copyOfRange(0, 16))
        )
        assertEquals("password=abc123", String(cipher.doFinal(raw.copyOfRange(16, raw.size))))
    }

    @Test
    fun encryptWire_staticKeyDiffersFromSaltKey() {
        val iv = ByteArray(16)
        val a = TendaCrypto.encryptWireWithIv("module1=lanCfg", null, iv)
        val b = TendaCrypto.encryptWireWithIv(
            "module1=lanCfg", "0123456789abcdef0123456789abcdef", iv
        )
        assertFalse(a == b)
    }

    @Test
    fun dashboard_parsesMockStatus() {
        val json = JSONObject(
            """
            {"internetStatus":{"wanConnectStatus":"1310206"},
             "deviceStastics":{"statusOnlineNumber":"2","statusDownSpeed":"245.5","statusUpSpeed":"41.2"},
             "systemInfo":{"wanType":"dhcp","statusWanIP":"203.0.113.10",
               "statusWanGaterway":"203.0.113.1","statusWanDns1":"94.140.14.14",
               "statusWanDns2":"94.140.15.15","statusWanMAC":"D8:32:14:00:11:22",
               "lanIP":"192.168.1.1","wanConnectTime":"3665"},
             "wifiRelay":{"wifiRelayType":"disabled"}}
            """.trimIndent()
        )
        val d = Dashboard.parse(json)
        assertTrue(d.online)
        assertEquals("2", d.clients)
        assertEquals("192.168.1.1", d.lanIp)
        assertEquals("94.140.14.14, 94.140.15.15", d.dns)
        assertEquals("1h 1m 5s", d.uptime)
    }

    @Test
    fun qosLines_blockAndUnblockUseVerifiedTabOrder() {
        val online = listOf(
            Device("phone", "", "192.168.1.100", "AA:BB:CC:DD:EE:FF", "wifi", "10", "2", "38528", "38528"),
            Device("pc", "My PC", "192.168.1.101", "11:22:33:44:55:66", "wires", "50", "5", "512", "128")
        )
        val blocked = listOf(
            Device("tv", "", "", "22:33:44:55:66:77", "wifi", "0", "0", "0", "0", blocked = true)
        )
        val lines = Device.qosLines(online, blocked, "11:22:33:44:55:66", false).split("\n")
        assertEquals("phone\t\tAA:BB:CC:DD:EE:FF\t38528\t38528\ttrue", lines[0])
        // blocked target: limits zeroed, access false; remark kept (differs from hostname)
        assertEquals("pc\tMy PC\t11:22:33:44:55:66\t0\t0\tfalse", lines[1])
        assertEquals("tv\t\t22:33:44:55:66:77\t0\t0\tfalse", lines[2])

        val unblock = Device.qosLines(online, blocked, "22:33:44:55:66:77", true).split("\n")
        assertEquals(2, unblock.size) // unblocked device leaves the blacklist section
    }

    @Test
    fun wifiAndLan_parseMockShapes() {
        val wifi = WifiConfig.parse(
            JSONObject(
                """{"wifiEn":{"wifiEn":"true"},
                    "wifiBasicCfg":{"wifiSSID":"403","wifiSecurityMode":"wpa2-psk",
                      "wifiPwd":"12345678","wifiHideSSID":"false"},
                    "wifiAdvCfg":{"wifiChannel":"auto","wifiBandwidth":"auto",
                      "wifiChannelCurrent":"6","wifiBandwidthCurrent":"20"},
                    "wifiPower":{"wifiPower":"normal"},
                    "wifiVirSsid":{"multiWifiEnable":"0","multiWifiSSID":"Guest","multiWifiPwd":""}}"""
            )
        )
        assertEquals("403", wifi.ssid)
        assertEquals("medium", wifi.power) // stock "normal" maps to UI medium
        assertEquals("Auto", wifi.bandwidth)

        val lan = LanConfig.parse(
            JSONObject(
                """{"lanIP":"192.168.1.1","lanMask":"255.255.255.0","dhcpEn":"true",
                    "lanDhcpStartIP":"192.168.1.100","lanDhcpEndIP":"192.168.1.200",
                    "lanDns1":"94.140.14.14","lanDns2":"94.140.15.15"}"""
            )
        )
        assertTrue(lan.loaded)
        assertEquals("94.140.14.14", lan.dns1)
        assertFalse(LanConfig.parse(JSONObject("{}")).loaded)
    }

    @Test
    fun fmt_helpers() {
        assertEquals("245.5 KB/s", Fmt.speed("245.5"))
        assertEquals("2.00 MB/s", Fmt.speed("2048"))
        assertTrue(Fmt.isIp("192.168.1.1"))
        assertFalse(Fmt.isIp("192.168.1.999"))
        assertTrue(Fmt.isMac("aa:bb:cc:dd:ee:ff"))
        assertEquals("Unlimited", Fmt.limitLabel("38528"))
        assertEquals("38528", Fmt.limitOut(""))
        assertEquals("512", Fmt.limitOut("512"))
    }

    @Test
    fun errMessages_areHonest() {
        assertEquals("Changes applied.", RouterApi.errMessage("0"))
        assertTrue(RouterApi.errMessage("").contains("did not confirm"))
        assertEquals("Operation failed (code 7).", RouterApi.errMessage("7"))
        assertEquals("http://192.168.1.1/", RouterApi.normalize("192.168.1.1"))
    }
}
