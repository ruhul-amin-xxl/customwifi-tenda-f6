package com.customwifi.tendaf6

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Single source of truth for the native app. All router I/O runs on IO;
 * Compose reads snapshot state, so screens feel instant and animated.
 */
class AppState(context: Context) {
    private val prefs = context.getSharedPreferences("customwifi", Context.MODE_PRIVATE)

    var host by mutableStateOf(prefs.getString("host", "192.168.1.1") ?: "192.168.1.1")
    var themeName by mutableStateOf(prefs.getString("theme", "Teal") ?: "Teal")

    init { ThemeStore.select(themeName) }

    fun setTheme(name: String) {
        themeName = name
        ThemeStore.select(name)
        prefs.edit().putString("theme", name).apply()
    }
    var loggedIn by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var messageIsError by mutableStateOf(false)

    var dashboard by mutableStateOf<Dashboard?>(null)
    var devices by mutableStateOf<List<Device>>(emptyList())
    var blocked by mutableStateOf<List<Device>>(emptyList())
    var myIp by mutableStateOf("")
    var wifi by mutableStateOf<WifiConfig?>(null)
    var apIsolation by mutableStateOf(false)
    var wan by mutableStateOf<WanConfig?>(null)
    var lan by mutableStateOf<LanConfig?>(null)
    var portRules by mutableStateOf<List<PortRule>>(emptyList())
    var dmzEnabled by mutableStateOf(false)
    var dmzIp by mutableStateOf("")
    var upnpEnabled by mutableStateOf(true)
    var ddnsEnabled by mutableStateOf(false)
    var ddnsServer by mutableStateOf("")
    var ddnsDomain by mutableStateOf("")
    var ddnsUser by mutableStateOf("")
    var ddnsPass by mutableStateOf("")
    var softVersion by mutableStateOf("")
    var hasPassword by mutableStateOf(true)
    var relayMode by mutableStateOf("disabled")
    var relaySsid by mutableStateOf("")
    var relayStatus by mutableStateOf("")
    var syslog by mutableStateOf("")

    val api = RouterApi(host)

    fun show(msg: String, error: Boolean = false) {
        message = msg
        messageIsError = error
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    /** Run an action with busy flag + honest error surfacing. Returns true on success. */
    suspend fun run(showBusy: Boolean = true, block: suspend () -> String?): Boolean {
        if (showBusy) busy = true
        return try {
            val msg = block()
            if (msg != null) show(msg)
            true
        } catch (e: SessionExpiredException) {
            loggedIn = false
            show(e.message ?: "Session expired.", true)
            false
        } catch (e: Exception) {
            show(e.message ?: "Something went wrong.", true)
            false
        } finally {
            if (showBusy) busy = false
        }
    }

    suspend fun login(password: String): Boolean = run {
        api.setBaseUrl(host)
        io { api.login(password) }
        prefs.edit().putString("host", host.trim()).apply()
        loggedIn = true
        refreshDashboard()
        "Connected to $host"
    }

    suspend fun autoFind(context: Context): Boolean = run {
        val found = io { RouterDiscovery.discoverMinimalOs(context, "http://$host/") }
        if (found?.verifiedIp != null) {
            host = found.verifiedIp
            "Router found at ${found.verifiedIp}"
        } else {
            throw IllegalStateException("Router not found. Connect to the Tenda F6 Wi-Fi and try again.")
        }
    }

    suspend fun refreshDashboard() {
        val d = io {
            api.getJson(
                "goform/getStatus",
                "internetStatus,deviceStatistics,systemInfo,wanAdvCfg,wifiRelay"
            )
        }
        dashboard = Dashboard.parse(d)
        relayMode = d.obj("wifiRelay").str("wifiRelayType").ifBlank { "disabled" }
    }

    suspend fun refreshDevices() {
        val d = io { api.getJson("goform/getQos", "localhost,onlineList,blackList,macFilter") }
        myIp = d.obj("localhost").str("localhost")
        devices = d.optJSONArray("onlineList").objects().map { Device.parse(it) }
        blocked = d.optJSONArray("blackList").objects().map { Device.parse(it, blocked = true) }
    }

    suspend fun refreshWifi() {
        val d = io {
            api.getJson(
                "goform/getWifi",
                "wifiEn,wifiBasicCfg,wifiAdvCfg,wifiPower,wifiTime,wifiWPS,wifiVirSsid"
            )
        }
        wifi = WifiConfig.parse(d)
        val iso = io { api.getJson("goform/getNAT", "apIsolation") }
        apIsolation = iso.obj("apIsolation").str("apIsolationEn") == "true"
        val relay = io { api.getJson("goform/getWifiRelay", "wifiEn,wifiRelay") }
        val wr = relay.obj("wifiRelay")
        relayMode = wr.str("wifiRelayType").ifBlank { "disabled" }
        relaySsid = wr.str("wifiRelaySSID")
        relayStatus = when (wr.str("wifiRelayConnectStatus")) {
            "bridgeSuccess" -> "Linked"
            "disconnect" -> "Not linked"
            "pwdError" -> "Password error"
            else -> wr.str("wifiRelayConnectStatus")
        }
    }

    suspend fun refreshNetwork() {
        val d = io { api.getJson("goform/getWAN", "lanCfg,wanBasicCfg,wanAdvCfg,internetStatus") }
        wan = WanConfig.parse(d)
        val nat = io { api.getJson("goform/getNAT", "portList,dmz,upnp,ddns") }
        portRules = nat.optJSONArray("portList").objects().map { PortRule.parse(it) }
        dmzEnabled = nat.obj("dmz").str("dmzEn") == "true"
        dmzIp = nat.obj("dmz").str("dmzHostIP")
        upnpEnabled = nat.obj("upnp").str("upnpEn") != "false"
        val dd = nat.obj("ddns")
        ddnsEnabled = dd.str("ddnsEn") == "true"
        ddnsServer = dd.str("ddnsServer")
        ddnsDomain = dd.str("ddnsDomain")
        ddnsUser = dd.str("ddnsUser")
        ddnsPass = dd.str("ddnsPwd")
    }

    suspend fun refreshSystem() {
        val d = io {
            api.getJson("goform/getSysTools", "loginAuth,lanCfg,softWare,wifiRelay,sysTime")
        }
        hasPassword = d.obj("loginAuth").str("hasLoginPwd") == "true"
        lan = LanConfig.parse(d.obj("lanCfg"))
        softVersion = d.obj("softWare").str("softVersion")
        relayMode = d.obj("wifiRelay").str("wifiRelayType").ifBlank { relayMode }
    }

    /** POST helper: returns router errCode, throws SessionExpired on 101. */
    suspend fun post(path: String, fields: Map<String, String>): String {
        val code = io { api.postForm(path, fields) }
        if (code == "101") throw SessionExpiredException()
        return code
    }

    val bridgeExposed: Boolean get() = relayMode == "client+ap" || relayMode == "ap"

    /** One-tap fix for bridge exposure: WISP (wireless) or Standard WAN Router (wired AP). */
    suspend fun enablePrivateMode(): String {
        if (relayMode == "ap") {
            val code = post("goform/setWifiRelay", linkedMapOf(
                "module1" to "wifiRelay", "wifiRelayType" to "disabled"))
            check(code)
            return "Private Router Mode applying — cable must be in the F6 WAN port. Router restarting; reconnect to its Wi-Fi."
        }
        val relay = io { api.getJson("goform/getWifiRelay", "wifiEn,wifiRelay") }
        val wr = relay.obj("wifiRelay")
        val ssid = wr.str("wifiRelaySSID")
        if (ssid.isBlank()) throw IllegalStateException("Select your main router Wi-Fi first (Wi-Fi tab).")
        val code = post("goform/setWifiRelay", linkedMapOf(
            "module1" to "wifiRelay",
            "wifiRelayType" to "wisp",
            "wifiRelaySSID" to ssid,
            "wifiRelayMAC" to wr.str("wifiRelayMAC"),
            "wifiRelaySecurityMode" to wr.str("wifiRelaySecurityMode").ifBlank { "none" }.lowercase(),
            "wifiRelayChannel" to wr.str("wifiRelayChannel").ifBlank { "1" },
            "wifiRelayPwd" to wr.str("wifiRelayPwd")
        ))
        check(code)
        return "Private WISP applying — main router will see only \"router\". Router restarting; reconnect to its Wi-Fi."
    }

    fun check(code: String): String {
        if (!RouterApi.isSuccess(code)) throw IllegalStateException(RouterApi.errMessage(code))
        return RouterApi.errMessage(code)
    }
}
