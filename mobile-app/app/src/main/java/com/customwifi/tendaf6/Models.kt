package com.customwifi.tendaf6

import org.json.JSONArray
import org.json.JSONObject

fun JSONObject.obj(key: String): JSONObject = optJSONObject(key) ?: JSONObject()
fun JSONObject.str(key: String): String = optString(key, "")
fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}

data class Dashboard(
    val online: Boolean,
    val statusText: String,
    val clients: String,
    val downSpeed: String,
    val upSpeed: String,
    val mode: String,
    val lanIp: String,
    val wanType: String,
    val wanIp: String,
    val gateway: String,
    val dns: String,
    val wanMac: String,
    val uptime: String
) {
    companion object {
        fun parse(d: JSONObject): Dashboard {
            val isx = d.obj("internetStatus")
            val ds = if (d.has("deviceStatistics")) d.obj("deviceStatistics") else d.obj("deviceStastics")
            val si = d.obj("systemInfo")
            val wr = d.obj("wifiRelay")
            val code = isx.str("wanConnectStatus")
            val stDigit = code.getOrNull(1)?.toString() ?: ""
            val msgKey = if (code.length >= 7) code.substring(3, 7) else ""
            val messages = mapOf(
                "0201" to "Connecting…", "0202" to "Connected", "0203" to "Disconnected",
                "0204" to "No cable / no upstream", "0205" to "MAC clone may be required",
                "0206" to "Connected", "0207" to "Wrong PPPoE username/password"
            )
            return Dashboard(
                online = stDigit == "3" || msgKey == "0206" || msgKey == "0202",
                statusText = messages[msgKey] ?: if (code.isBlank()) "Unknown" else "Connection state $code",
                clients = ds.str("statusOnlineNumber").ifBlank { "0" },
                downSpeed = Fmt.speed(ds.str("statusDownSpeed")),
                upSpeed = Fmt.speed(ds.str("statusUpSpeed")),
                mode = Fmt.mode(wr.str("wifiRelayType")),
                lanIp = si.str("lanIP"),
                wanType = si.str("wanType").uppercase(),
                wanIp = si.str("statusWanIP"),
                gateway = si.str("statusWanGaterway"),
                dns = listOf(si.str("statusWanDns1"), si.str("statusWanDns2"))
                    .filter { it.isNotBlank() }.joinToString(", "),
                wanMac = si.str("statusWanMAC"),
                uptime = Fmt.uptime(si.str("wanConnectTime"))
            )
        }
    }
}

data class Device(
    val hostname: String,
    val remark: String,
    val ip: String,
    val mac: String,
    val connectType: String,
    val downSpeed: String,
    val upSpeed: String,
    val downLimit: String,
    val upLimit: String,
    val blocked: Boolean = false
) {
    val name: String get() = remark.ifBlank { hostname.ifBlank { "Unknown device" } }
    companion object {
        fun parse(o: JSONObject, blocked: Boolean = false) = Device(
            hostname = o.str("qosListHostname"),
            remark = o.str("qosListRemark"),
            ip = o.str("qosListIP"),
            mac = Fmt.normMac(o.str("qosListMac")),
            connectType = o.str("qosListConnectType"),
            downSpeed = o.str("qosListDownSpeed"),
            upSpeed = o.str("qosListUpSpeed"),
            downLimit = o.str("qosListDownLimit"),
            upLimit = o.str("qosListUpLimit"),
            blocked = blocked
        )

        /** Verified eCos tab order: hostname \t remark \t MAC \t upLimit \t downLimit \t access */
        fun qosLines(
            online: List<Device>,
            blocked: List<Device>,
            targetMac: String?,
            targetAllow: Boolean,
            edits: Map<String, Triple<String, String, String>> = emptyMap()
        ): String {
            val lines = mutableListOf<String>()
            for (d in online) {
                val permit = if (targetMac != null && d.mac == targetMac) targetAllow else true
                val ed = edits[d.mac]
                val remark = when {
                    ed == null -> d.remark
                    ed.first.isNotBlank() && ed.first != d.hostname -> ed.first
                    else -> ""
                }
                val up = if (permit) Fmt.limitOut(ed?.third ?: d.upLimit) else "0"
                val down = if (permit) Fmt.limitOut(ed?.second ?: d.downLimit) else "0"
                lines += listOf(d.hostname, remark, d.mac, up, down, permit.toString())
                    .joinToString("\t")
            }
            for (b in blocked) {
                if (targetMac != null && b.mac == targetMac && targetAllow) continue
                lines += listOf(b.hostname, b.remark, b.mac, "0", "0", "false").joinToString("\t")
            }
            return lines.joinToString("\n")
        }
    }
}

data class WifiConfig(
    val enabled: Boolean,
    val ssid: String,
    val security: String,
    val password: String,
    val hideSsid: Boolean,
    val mode: String,
    val channel: String,
    val bandwidth: String,
    val power: String,
    val currentChannel: String,
    val currentBandwidth: String,
    val guestEnabled: Boolean,
    val guestSsid: String,
    val guestPassword: String,
    val wpsEnabled: Boolean,
    val wpsPin: String,
    val scheduleEnabled: Boolean,
    val scheduleStart: String,
    val scheduleEnd: String
) {
    companion object {
        fun parse(d: JSONObject): WifiConfig {
            val we = d.obj("wifiEn"); val wb = d.obj("wifiBasicCfg"); val wa = d.obj("wifiAdvCfg")
            val wp = d.obj("wifiPower"); val wt = d.obj("wifiTime"); val wps = d.obj("wifiWPS")
            val wv = d.obj("wifiVirSsid")
            var sec = wb.str("wifiSecurityMode").lowercase().ifBlank { "wpa2-psk" }
            if (sec == "wpa/wpa2-psk") sec = "wpa&wpa2"
            val close = wt.str("wifiTimeClose").split("-")
            return WifiConfig(
                enabled = we.str("wifiEn") == "true",
                ssid = wb.str("wifiSSID"),
                security = sec,
                password = wb.str("wifiPwd"),
                hideSsid = wb.str("wifiHideSSID") == "true",
                mode = wa.str("wifiMode").ifBlank { "11bgn" },
                channel = wa.str("wifiChannel").ifBlank { "auto" },
                bandwidth = wa.str("wifiBandwidth").ifBlank { "Auto" }
                    .let { if (it.equals("auto", true)) "Auto" else it },
                power = wp.str("wifiPower").let { if (it == "normal") "medium" else it.ifBlank { "high" } },
                currentChannel = wa.str("wifiChannelCurrent"),
                currentBandwidth = wa.str("wifiBandwidthCurrent"),
                guestEnabled = wv.str("multiWifiEnable") == "1",
                guestSsid = wv.str("multiWifiSSID"),
                guestPassword = wv.str("multiWifiPwd"),
                wpsEnabled = wps.str("wpsEn") == "true",
                wpsPin = wps.str("wpsPIN"),
                scheduleEnabled = wt.str("wifiTimeEn") == "true",
                scheduleStart = close.getOrNull(0)?.ifBlank { "00:00" } ?: "00:00",
                scheduleEnd = close.getOrNull(1)?.ifBlank { "07:00" } ?: "07:00"
            )
        }
    }
}

data class WanConfig(
    val type: String,
    val pppoeUser: String,
    val pppoePass: String,
    val ip: String,
    val mask: String,
    val gateway: String,
    val dns1: String,
    val dns2: String,
    val macMode: String,
    val macRouter: String,
    val macHost: String,
    val macCurrent: String
) {
    companion object {
        fun parse(d: JSONObject): WanConfig {
            val wb = d.obj("wanBasicCfg"); val wa = d.obj("wanAdvCfg")
            return WanConfig(
                type = wb.str("wanType").ifBlank { "dhcp" },
                pppoeUser = wb.str("wanPPPoEUser"),
                pppoePass = wb.str("wanPPPoEPwd"),
                ip = wb.str("wanIP"),
                mask = wb.str("wanMask").ifBlank { "255.255.255.0" },
                gateway = wb.str("wanGateway"),
                dns1 = wb.str("wanDns1"),
                dns2 = wb.str("wanDns2"),
                macMode = wa.str("macClone").ifBlank { "default" },
                macRouter = wa.str("macRouter"),
                macHost = wa.str("macHost"),
                macCurrent = wa.str("macCurrentWan")
            )
        }
    }
}

data class LanConfig(
    val ip: String,
    val mask: String,
    val dhcpEnabled: Boolean,
    val poolStart: String,
    val poolEnd: String,
    val dns1: String,
    val dns2: String,
    val loaded: Boolean
) {
    companion object {
        fun parse(o: JSONObject): LanConfig = LanConfig(
            ip = o.str("lanIP"),
            mask = o.str("lanMask"),
            dhcpEnabled = o.str("dhcpEn") == "true",
            poolStart = o.str("lanDhcpStartIP"),
            poolEnd = o.str("lanDhcpEndIP"),
            dns1 = o.str("lanDns1"),
            dns2 = o.str("lanDns2"),
            loaded = o.str("lanIP").isNotBlank() && o.str("lanMask").isNotBlank()
        )
    }
}

data class PortRule(
    val name: String,
    val internalIp: String,
    val internalPort: String,
    val externalPort: String,
    val protocol: String
) {
    companion object {
        fun parse(o: JSONObject) = PortRule(
            name = o.str("name"),
            internalIp = o.str("portListIntranetIP"),
            internalPort = o.str("portListIntranetPort"),
            externalPort = o.str("portListExtranetPort"),
            protocol = o.str("portListProtocol").ifBlank { "both" }
        )

        fun encode(rules: List<PortRule>): String = rules.joinToString("~") {
            "${it.internalIp};${it.internalPort};${it.externalPort};${it.protocol}"
        }
    }
}
