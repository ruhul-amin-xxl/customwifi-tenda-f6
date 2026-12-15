package com.customwifi.tendaf6

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Discovers ONLY the Tenda F6 Minimal OS router on Wi-Fi, strictly distinguishing it from
 * an upstream stock Tenda main router (e.g. 192.168.0.1) when F6 runs in Repeater/AP mode
 * (e.g. 192.168.0.108 / 192.168.0.109).
 *
 * Created by Ruhul Amin Bokshi
 */
object RouterDiscovery {
    const val DEFAULT_HOST = "customwifi.com"
    const val FALLBACK_IP = "192.168.1.1"
    const val ALT_FALLBACK_IP = "192.168.0.1"
    const val WISP_FALLBACK_IP = "192.168.2.1"
    private val HOST_REGEX = Regex("^[a-zA-Z0-9.-]{1,63}(:[0-9]{1,5})?$")

    data class DiscoveryResult(
        val loadUrl: String,
        val displayLabel: String,
        val verifiedIp: String?
    )

    fun normalizeBaseUrl(rawInput: String): String? {
        var s = rawInput.trim()
        if (s.isEmpty()) return null
        if (s.startsWith("https://", ignoreCase = true)) {
            s = s.substring(8)
        } else if (s.startsWith("http://", ignoreCase = true)) {
            s = s.substring(7)
        }
        s = s.substringBefore('/').trim()
        if (!HOST_REGEX.matches(s)) return null
        return "http://$s/"
    }

    fun getWifiGatewayIp(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val net = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(net) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val lp = cm.getLinkProperties(net) ?: return null
        for (route in lp.routes) {
            val gw = route.gateway
            if (route.isDefaultRoute && gw is Inet4Address && !gw.isLoopbackAddress) {
                return gw.hostAddress
            }
        }
        return null
    }

    fun getWifiDnsServers(context: Context): List<String> {
        val out = LinkedHashSet<String>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val net = cm?.activeNetwork
        val lp = if (net != null) cm.getLinkProperties(net) else null
        if (lp != null) {
            for (dns in lp.dnsServers) {
                if (dns is Inet4Address && !dns.isLoopbackAddress) {
                    dns.hostAddress?.let(out::add)
                }
            }
        }
        getWifiGatewayIp(context)?.let(out::add)
        out.add(FALLBACK_IP)
        return out.toList()
    }

    fun getWifiIpv4Address(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val net = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(net) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        val lp = cm.getLinkProperties(net) ?: return null
        for (la in lp.linkAddresses) {
            val addr = la.address
            if (addr is Inet4Address && !addr.isLoopbackAddress) {
                return addr.hostAddress
            }
        }
        return null
    }

    fun subnetPrefix24(ip: String?): String? {
        if (ip.isNullOrBlank()) return null
        val parts = ip.trim().split('.')
        if (parts.size != 4) return null
        for (p in parts) {
            val n = p.toIntOrNull() ?: return null
            if (n !in 0..255) return null
        }
        return "${parts[0]}.${parts[1]}.${parts[2]}"
    }

    /**
     * Strictly verifies Tenda F6 Minimal OS via GET /manifest.json (HTTP 200 JSON containing
     * "CustomWiFi" or "Tenda F6"). Stock Tenda main routers (e.g. 192.168.0.1) return HTTP 302
     * on /manifest.json and are 100% rejected.
     */
    fun isMinimalOsManifest(httpCode: Int, body: String): Boolean {
        if (httpCode != 200) return false
        return body.contains("CustomWiFi") || body.contains("Tenda F6")
    }

    fun probeMinimalOsRouter(baseUrl: String, timeoutMs: Int = 1200): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("${baseUrl.trimEnd('/')}/manifest.json")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                useCaches = false
            }
            val code = conn.responseCode
            if (code == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                isMinimalOsManifest(code, body)
            } else {
                false
            }
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Sends a raw IPv4 A-only UDP DNS query for customwifi.com directly to the LAN DNS/gateway.
     * Bypasses:
     *   1) Android's 5-second IPv6 AAAA wait (eCos bridge_input drops AAAA for customwifi.com),
     *   2) Android Private DNS (DNS-over-TLS),
     *   3) Stale OS/WebView DNS caches pointing customwifi.com to 192.168.0.1.
     */
    fun buildDnsAQueryPacket(domain: String, txId: Int = 0x4636): ByteArray {
        val out = ByteArrayOutputStream(64)
        out.write((txId shr 8) and 0xFF)
        out.write(txId and 0xFF)
        out.write(0x01); out.write(0x00) // standard query, RD=1
        out.write(0x00); out.write(0x01) // QDCOUNT=1
        out.write(0x00); out.write(0x00) // ANCOUNT=0
        out.write(0x00); out.write(0x00) // NSCOUNT=0
        out.write(0x00); out.write(0x00) // ARCOUNT=0
        for (label in domain.trim().trimEnd('.').split('.')) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size and 0x3F)
            out.write(bytes)
        }
        out.write(0x00)
        out.write(0x00); out.write(0x01) // QTYPE = A (1)
        out.write(0x00); out.write(0x01) // QCLASS = IN (1)
        return out.toByteArray()
    }

    fun parseDnsAResponseIp(buf: ByteArray, len: Int, expectedTxId: Int = 0x4636): String? {
        if (len < 28) return null
        val rxId = ((buf[0].toInt() and 0xFF) shl 8) or (buf[1].toInt() and 0xFF)
        if (rxId != expectedTxId) return null
        val rcode = buf[3].toInt() and 0x0F
        val anCount = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
        if (rcode != 0 || anCount < 1) return null
        // Skip 12-byte header + QNAME + 4-byte QTYPE/QCLASS
        var pos = 12
        while (pos < len) {
            val l = buf[pos].toInt() and 0xFF
            if (l == 0) {
                pos += 1
                break
            }
            if ((l and 0xC0) == 0xC0) {
                pos += 2
                break
            }
            pos += 1 + l
        }
        pos += 4 // QTYPE + QCLASS
        for (i in 0 until anCount) {
            if (pos + 10 > len) return null
            val nameByte = buf[pos].toInt() and 0xFF
            pos += if ((nameByte and 0xC0) == 0xC0) {
                2
            } else {
                var p = pos
                while (p < len && (buf[p].toInt() and 0xFF) != 0) {
                    p += 1 + (buf[p].toInt() and 0xFF)
                }
                (p - pos) + 1
            }
            if (pos + 10 > len) return null
            val type = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
            val rdLen = ((buf[pos + 8].toInt() and 0xFF) shl 8) or (buf[pos + 9].toInt() and 0xFF)
            pos += 10
            if (pos + rdLen > len) return null
            if (type == 1 && rdLen == 4) {
                return "${buf[pos].toInt() and 0xFF}.${buf[pos + 1].toInt() and 0xFF}." +
                    "${buf[pos + 2].toInt() and 0xFF}.${buf[pos + 3].toInt() and 0xFF}"
            }
            pos += rdLen
        }
        return null
    }

    fun resolveCustomWifiViaUdp(context: Context, timeoutMs: Int = 700): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wifiNet = cm?.activeNetwork
        val query = buildDnsAQueryPacket(DEFAULT_HOST)
        for (dnsIp in getWifiDnsServers(context)) {
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket()
                sock.soTimeout = timeoutMs
                wifiNet?.bindSocket(sock)
                val target = InetAddress.getByName(dnsIp)
                sock.send(DatagramPacket(query, query.size, target, 53))
                val rxBuf = ByteArray(512)
                val rxPkt = DatagramPacket(rxBuf, rxBuf.size)
                sock.receive(rxPkt)
                val ip = parseDnsAResponseIp(rxBuf, rxPkt.length)
                if (!ip.isNullOrBlank()) return ip
            } catch (_: Exception) {
                // try next DNS server
            } finally {
                sock?.close()
            }
        }
        return null
    }

    /**
     * Fast 32-thread /24 LAN scan for Tenda F6 Minimal OS (/manifest.json == 200).
     * Finds the F6 (e.g. 192.168.0.109) even when the phone is connected directly to the
     * upstream main router's Wi-Fi AP or when DHCP assigned a new repeater IP!
     */
    fun scanSubnetForMinimalOs(prefix24: String, selfIp: String?, skipIps: Set<String>): String? {
        val winner = AtomicReference<String?>(null)
        val pool = Executors.newFixedThreadPool(32)
        return try {
            val tasks = ArrayList<Callable<Unit>>(254)
            for (host in 1..254) {
                val ip = "$prefix24.$host"
                if (ip == selfIp || skipIps.contains(ip)) continue
                tasks.add(Callable {
                    if (winner.get() == null && probeMinimalOsRouter("http://$ip/", timeoutMs = 450)) {
                        winner.compareAndSet(null, ip)
                    }
                })
            }
            pool.invokeAll(tasks, 4, TimeUnit.SECONDS)
            winner.get()
        } catch (_: Exception) {
            winner.get()
        } finally {
            pool.shutdownNow()
        }
    }

    /**
     * Decides whether the app can safely use http://customwifi.com/ or should load http://<verifiedIp>/
     * directly (preventing the app from hitting 192.168.0.1 due to stale DNS cache, Android Private DNS,
     * or associating with the main router's Wi-Fi AP).
     */
    private fun buildVerifiedResult(verifiedIp: String): DiscoveryResult {
        val systemResolvedIp = try {
            InetAddress.getByName(DEFAULT_HOST).hostAddress
        } catch (_: Exception) {
            null
        }
        return if (systemResolvedIp == verifiedIp) {
            DiscoveryResult(
                loadUrl = "http://$DEFAULT_HOST/",
                displayLabel = "$DEFAULT_HOST ($verifiedIp)",
                verifiedIp = verifiedIp
            )
        } else {
            DiscoveryResult(
                loadUrl = "http://$verifiedIp/",
                displayLabel = "$DEFAULT_HOST ($verifiedIp)",
                verifiedIp = verifiedIp
            )
        }
    }

    fun discoverMinimalOs(context: Context, savedUrl: String?): DiscoveryResult? {
        val checkedIps = HashSet<String>()

        // 1. Direct raw UDP IPv4 A query for customwifi.com -> strictly verified via /manifest.json
        val dnsIp = resolveCustomWifiViaUdp(context)
        if (!dnsIp.isNullOrBlank()) {
            checkedIps.add(dnsIp)
            if (probeMinimalOsRouter("http://$dnsIp/")) {
                return buildVerifiedResult(dnsIp)
            }
        }

        // 2. Previously saved router URL — ONLY accepted if /manifest.json confirms Tenda F6 Minimal OS!
        //    (Automatically rejects & purges a poisoned 192.168.0.1 main router entry!)
        val normalizedSaved = savedUrl?.let { normalizeBaseUrl(it) }
        if (normalizedSaved != null) {
            val host = runCatching { URL(normalizedSaved).host }.getOrNull()
            if (!host.isNullOrBlank() && !host.equals(DEFAULT_HOST, ignoreCase = true)) {
                checkedIps.add(host)
                if (probeMinimalOsRouter(normalizedSaved)) {
                    return buildVerifiedResult(host)
                }
            }
        }

        // 3. Direct gateway / Router-mode / WISP-mode fallback IPs (strictly verified via /manifest.json)
        val quickIps = LinkedHashSet<String>()
        getWifiGatewayIp(context)?.let(quickIps::add)
        quickIps.add(WISP_FALLBACK_IP)
        quickIps.add(FALLBACK_IP)
        quickIps.add(ALT_FALLBACK_IP)
        for (ip in quickIps) {
            if (checkedIps.add(ip) && probeMinimalOsRouter("http://$ip/")) {
                return buildVerifiedResult(ip)
            }
        }

        // 4. Full /24 LAN subnet scan for Tenda F6 Minimal OS (finds Repeater IP like 192.168.0.109 in <1s)
        val selfIp = getWifiIpv4Address(context)
        val prefix = subnetPrefix24(selfIp) ?: subnetPrefix24(getWifiGatewayIp(context))
        if (prefix != null) {
            val foundIp = scanSubnetForMinimalOs(prefix, selfIp, checkedIps)
            if (foundIp != null) {
                return buildVerifiedResult(foundIp)
            }
        }

        return null
    }
}
