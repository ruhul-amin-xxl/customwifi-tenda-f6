package com.customwifi.tendaf6

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouterDiscoveryTest {
    @Test
    fun normalizeBaseUrl_handlesCustomWifiAndIps() {
        assertEquals("http://customwifi.com/", RouterDiscovery.normalizeBaseUrl("customwifi.com"))
        assertEquals("http://customwifi.com/", RouterDiscovery.normalizeBaseUrl("http://customwifi.com/index.html"))
        assertEquals("http://192.168.0.109/", RouterDiscovery.normalizeBaseUrl("192.168.0.109"))
        assertNull(RouterDiscovery.normalizeBaseUrl("javascript:alert(1)"))
        assertNull(RouterDiscovery.normalizeBaseUrl(""))
    }

    @Test
    fun subnetPrefix24_extractsFirstThreeOctets() {
        assertEquals("192.168.0", RouterDiscovery.subnetPrefix24("192.168.0.109"))
        assertNull(RouterDiscovery.subnetPrefix24("192.168.0.999"))
        assertNull(RouterDiscovery.subnetPrefix24("customwifi.com"))
    }

    @Test
    fun isMinimalOsManifest_rejectsUpstreamStockTendaRouter() {
        // Upstream stock Tenda main router (192.168.0.1) returns 302 redirect to login.html
        val stockMainBody = "<html><body>This document has moved to <a href=\"http://192.168.0.1/login.html\">location</a>.</body></html>"
        assertFalse(RouterDiscovery.isMinimalOsManifest(302, stockMainBody))
        assertFalse(RouterDiscovery.isMinimalOsManifest(200, stockMainBody))

        // Tenda F6 Minimal OS (192.168.0.109) returns 200 JSON manifest
        val minimalOsManifest = """{"name":"CustomWiFi — Tenda F6 Control","short_name":"CustomWiFi"}"""
        assertTrue(RouterDiscovery.isMinimalOsManifest(200, minimalOsManifest))
    }

    @Test
    fun parseDnsAResponseIp_decodesLiveEcosHijackPacket() {
        // Exact 48-byte UDP packet captured live from Tenda F6 eCos bridge_input for customwifi.com -> 192.168.0.109
        val hex = "4636858000010001000000000a637573746f6d7769666903636f6d0000010001c00c00010001000000000004c0a8006d"
        val raw = ByteArray(hex.length / 2) { idx ->
            hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        assertEquals("192.168.0.109", RouterDiscovery.parseDnsAResponseIp(raw, raw.size, expectedTxId = 0x4636))
    }

    @Test
    fun tendaCrypto_hexMd5MatchesRfc1321() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", TendaCrypto.hexMd5("abc"))
    }
}
