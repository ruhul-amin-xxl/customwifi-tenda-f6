package com.customwifi.tendaf6

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun ScreenColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) { content(); Spacer(Modifier.height(8.dp)) }
}

@Composable
private fun LoadingCard(text: String) {
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg)
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = BrandRed, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text(text, color = Muted)
        }
    }
}

// --------------------------------------------------------------- Dashboard

@Composable
fun DashboardScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    val history = remember { mutableStateListOf<Float>() }
    LaunchedEffect(state.loggedIn) {
        while (true) {
            state.run(showBusy = false) { state.refreshDashboard(); null }
            state.dashboard?.let {
                val v = it.downSpeed.substringBefore(' ').toFloatOrNull() ?: 0f
                history.add(v)
                while (history.size > 24) history.removeAt(0)
            }
            delay(4000)
        }
    }
    ScreenColumn {
        val d = state.dashboard
        RiseIn {
            HeroHeader(
                title = "CustomWiFi",
                subtitle = if (d == null) "Connecting to ${state.host}…"
                else "${d.mode} • ${d.statusText}",
                online = d?.online
            )
        }
        if (d == null) {
            LoadingCard("Loading router status…")
        } else {
            RiseIn(40) {
                SectionCard("Network Map", Icons.Filled.Router, d.mode) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MapNode(Icons.Filled.Public, "Internet", d.wanIp.ifBlank { "—" }, d.online)
                        MapLink(d.online)
                        MapNode(Icons.Filled.Router, "CustomWiFi", d.lanIp.ifBlank { state.host }, true)
                        MapLink(true)
                        MapNode(Icons.Filled.Devices, "Devices", d.clients + " online", true)
                    }
                }
            }
            if (state.bridgeExposed) {
                RiseIn(50) {
                    SectionCard("Devices exposed to main router", Icons.Filled.Block, "Bridge mode") {
                        Text(
                            "Your main router can see every client name, IP and MAC because the F6 is in " +
                                "transparent bridge mode. Switch to Private Router Mode so it only sees one device named \"router\"." +
                                if (state.relayMode == "ap") " Move the cable into the F6 WAN port first." else "",
                            color = Muted
                        )
                        Button(
                            enabled = !state.busy,
                            onClick = { scope.launch { state.run { state.enablePrivateMode() } } },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("Hide Devices") }
                    }
                }
            }
            RiseIn(60) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile("Connected Devices", d.clients, Icons.Filled.Devices, Modifier.weight(1f))
                    StatTile("Download", d.downSpeed, Icons.Filled.Download, Modifier.weight(1f))
                    StatTile("Upload", d.upSpeed, Icons.Filled.Upload, Modifier.weight(1f))
                }
            }
            RiseIn(120) {
                SectionCard("Real-Time Traffic", Icons.Filled.Speed, "Download speed, last samples") {
                    if (history.size < 2) {
                        Text("Collecting samples…", color = Muted)
                    } else {
                        Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                            val max = (history.maxOrNull() ?: 1f).coerceAtLeast(1f)
                            val stepX = size.width / (history.size - 1).coerceAtLeast(1)
                            val path = Path()
                            history.forEachIndexed { i, v ->
                                val x = i * stepX
                                val y = size.height - (v / max) * (size.height - 10f) - 5f
                                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(path, BrandRed, style = Stroke(width = 3f))
                            val last = history.last()
                            drawCircle(
                                BrandRed, radius = 5f,
                                center = Offset(size.width, size.height - (last / max) * (size.height - 10f) - 5f)
                            )
                        }
                    }
                }
            }
            RiseIn(180) {
                SectionCard("Internet", Icons.Filled.Public, d.statusText) {
                    InfoRow("Uplink type", d.wanType)
                    InfoRow("WAN IP", d.wanIp)
                    InfoRow("Gateway", d.gateway)
                    InfoRow("DNS", d.dns)
                    InfoRow("WAN MAC", d.wanMac)
                    InfoRow("Uptime", d.uptime)
                    InfoRow("Router IP", d.lanIp.ifBlank { state.host })
                }
            }
            RiseIn(240) {
                OutlinedButton(
                    onClick = { scope.launch { state.run { state.refreshDashboard(); "Status refreshed." } } },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Refresh now") }
            }
        }
    }
}

// ----------------------------------------------------------------- Devices

@Composable
fun DevicesScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var confirmBlock by remember { mutableStateOf<Device?>(null) }
    LaunchedEffect(Unit) { state.run(showBusy = false) { state.refreshDevices(); null } }

    val shown by remember(query, state.devices) {
        derivedStateOf {
            state.devices.filter {
                query.isBlank() || it.name.contains(query, true) ||
                    it.ip.contains(query) || it.mac.contains(query, true)
            }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "hero") {
            HeroHeader("Devices", "${state.devices.size} online • tap Block to cut a device off", null)
        }
        item(key = "search") {
            Field("Search devices", query, { query = it }, placeholder = "Name, IP or MAC")
        }
        if (state.devices.isEmpty()) {
            item(key = "loading") { LoadingCard("Loading devices…") }
        }
        items(shown, key = { it.mac }) { dev ->
            DeviceCard(
                dev = dev,
                isMe = dev.ip == state.myIp,
                busy = state.busy,
                onBlock = { confirmBlock = dev },
                onSave = { name, down, up ->
                    scope.launch {
                        state.run {
                            val edits = mapOf(dev.mac to Triple(name, down, up))
                            val lines = Device.qosLines(state.devices, state.blocked, null, true, edits)
                            val code = state.post(
                                "goform/setQos",
                                linkedMapOf("module1" to "qosList", "qosList" to lines)
                            )
                            val msg = state.check(code)
                            state.refreshDevices()
                            msg
                        }
                    }
                }
            )
        }
        item(key = "blocked") {
        if (state.blocked.isNotEmpty()) {
            RiseIn {
                SectionCard("Blocked devices", Icons.Filled.Block) {
                    state.blocked.forEach { dev ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(dev.name, fontWeight = FontWeight.Bold, color = Ink)
                                Text(dev.mac, color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(
                                enabled = !state.busy,
                                onClick = {
                                    scope.launch {
                                        state.run {
                                            val lines = Device.qosLines(
                                                state.devices, state.blocked, dev.mac, true
                                            )
                                            val code = state.post(
                                                "goform/setQos",
                                                linkedMapOf("module1" to "qosList", "qosList" to lines)
                                            )
                                            val msg = state.check(code)
                                            state.refreshDevices()
                                            msg
                                        }
                                    }
                                }
                            ) { Text("Unblock") }
                        }
                    }
                }
            }
        }
        }
    }

    confirmBlock?.let { dev ->
        AlertDialog(
            onDismissRequest = { confirmBlock = null },
            title = { Text("Block ${dev.name}?") },
            text = { Text("This device (${dev.mac}) will lose internet access until you unblock it.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = BrandRed),
                    onClick = {
                        confirmBlock = null
                        scope.launch {
                            state.run {
                                val lines = Device.qosLines(state.devices, state.blocked, dev.mac, false)
                                val code = state.post(
                                    "goform/setQos",
                                    linkedMapOf("module1" to "qosList", "qosList" to lines)
                                )
                                val msg = state.check(code)
                                state.refreshDevices()
                                msg
                            }
                        }
                    }
                ) { Text("Block") }
            },
            dismissButton = { TextButton(onClick = { confirmBlock = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun DeviceCard(
    dev: Device,
    isMe: Boolean,
    busy: Boolean,
    onBlock: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var expanded by remember(dev.mac) { mutableStateOf(false) }
    var name by remember(dev.mac) { mutableStateOf(dev.name) }
    var down by remember(dev.mac) {
        mutableStateOf(if (Fmt.limitLabel(dev.downLimit) == "Unlimited") "" else dev.downLimit)
    }
    var up by remember(dev.mac) {
        mutableStateOf(if (Fmt.limitLabel(dev.upLimit) == "Unlimited") "" else dev.upLimit)
    }
    Card(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(SoftTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (dev.connectType == "wifi") Icons.Filled.Wifi else Icons.Filled.Router,
                        null, tint = BrandRed
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        dev.name + if (isMe) "  •  This phone" else "",
                        fontWeight = FontWeight.Bold, color = Ink
                    )
                    Text("${dev.ip} • ${dev.mac}", color = Muted,
                        style = MaterialTheme.typography.bodySmall)
                    Text(
                        "↓ ${Fmt.speed(dev.downSpeed)}  ↑ ${Fmt.speed(dev.upSpeed)}" +
                            "  •  Limit ↓ ${Fmt.limitLabel(dev.downLimit)} ↑ ${Fmt.limitLabel(dev.upLimit)}",
                        color = Muted, style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.weight(1f)) {
                    Text(if (expanded) "Close" else "Rename / Limit")
                }
                if (!isMe) {
                    Button(
                        onClick = onBlock, enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandRed),
                        modifier = Modifier.weight(1f)
                    ) { Text("Block") }
                }
            }
            androidx.compose.animation.AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Device name", name, { name = it })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("Down limit KB/s", down, { down = it.filter { c -> c.isDigit() } },
                        Modifier.weight(1f), keyboardType = KeyboardType.Number,
                        placeholder = "Unlimited")
                    Field("Up limit KB/s", up, { up = it.filter { c -> c.isDigit() } },
                        Modifier.weight(1f), keyboardType = KeyboardType.Number,
                        placeholder = "Unlimited")
                }
                PrimaryButton("Save device", busy) { onSave(name.trim(), down, up) }
            }
            }
        }
    }
}

// -------------------------------------------------------------------- WiFi

@Composable
fun WifiScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { state.run(showBusy = false) { state.refreshWifi(); null } }
    val cfg = state.wifi

    ScreenColumn {
        RiseIn { HeroHeader("Wi-Fi", cfg?.let { "${it.ssid} • Channel ${it.currentChannel}" } ?: "Loading…", null) }
        if (cfg == null) {
            LoadingCard("Loading Wi-Fi settings…")
        } else {
            var enabled by remember(cfg) { mutableStateOf(cfg.enabled) }
            var ssid by remember(cfg) { mutableStateOf(cfg.ssid) }
            var security by remember(cfg) { mutableStateOf(cfg.security) }
            var password by remember(cfg) { mutableStateOf(cfg.password) }
            var hide by remember(cfg) { mutableStateOf(cfg.hideSsid) }
            var mode by remember(cfg) { mutableStateOf(cfg.mode) }
            var channel by remember(cfg) { mutableStateOf(cfg.channel) }
            var bandwidth by remember(cfg) { mutableStateOf(cfg.bandwidth) }
            var power by remember(cfg) { mutableStateOf(cfg.power) }
            var guestOn by remember(cfg) { mutableStateOf(cfg.guestEnabled) }
            var guestSsid by remember(cfg) { mutableStateOf(cfg.guestSsid) }
            var guestPass by remember(cfg) { mutableStateOf(cfg.guestPassword) }
            var wpsOn by remember(cfg) { mutableStateOf(cfg.wpsEnabled) }
            var schedOn by remember(cfg) { mutableStateOf(cfg.scheduleEnabled) }
            var schedStart by remember(cfg) { mutableStateOf(cfg.scheduleStart) }
            var schedEnd by remember(cfg) { mutableStateOf(cfg.scheduleEnd) }
            var isolation by remember(state.apIsolation) { mutableStateOf(state.apIsolation) }

            RiseIn(60) {
                SectionCard("Main network", Icons.Filled.Wifi, "2.4 GHz • now on channel ${cfg.currentChannel} / ${cfg.currentBandwidth} MHz") {
                    SwitchRow("Wi-Fi enabled", null, enabled) { enabled = it }
                    Field("Network name (SSID)", ssid, { ssid = it })
                    DropdownField(
                        "Security", security,
                        listOf(
                            "none" to "Open (no password)",
                            "wpa-psk" to "WPA-PSK",
                            "wpa2-psk" to "WPA2-PSK",
                            "wpa&wpa2" to "WPA/WPA2-PSK"
                        )
                    ) { security = it }
                    if (security != "none") Field("Wi-Fi password", password, { password = it }, password = true)
                    SwitchRow("Hide SSID", "Network name won't be broadcast", hide) { hide = it }
                    SwitchRow("AP isolation", "Wi-Fi clients can't see each other", isolation) { isolation = it }
                }
            }
            RiseIn(120) {
                SectionCard("Radio", Icons.Filled.Speed) {
                    DropdownField(
                        "Mode", mode,
                        listOf("11b" to "802.11b", "11g" to "802.11g", "11bg" to "802.11b/g",
                            "11bgn" to "802.11b/g/n")
                    ) { mode = it }
                    DropdownField(
                        "Channel", channel,
                        listOf("auto" to "Auto") + (1..13).map { it.toString() to "Channel $it" }
                    ) { channel = it }
                    DropdownField(
                        "Bandwidth", bandwidth,
                        listOf("Auto" to "Auto", "20" to "20 MHz", "40" to "40 MHz")
                    ) { bandwidth = it }
                    DropdownField(
                        "Transmit power", power,
                        listOf("low" to "Low", "medium" to "Medium", "high" to "High")
                    ) { power = it }
                }
            }
            RiseIn(180) {
                SectionCard("Guest network", Icons.Filled.Public) {
                    SwitchRow("Guest Wi-Fi", null, guestOn) { guestOn = it }
                    if (guestOn) {
                        Field("Guest SSID", guestSsid, { guestSsid = it })
                        Field("Guest password", guestPass, { guestPass = it }, password = true,
                            placeholder = "Blank = open")
                    }
                }
            }
            RiseIn(240) {
                SectionCard("WPS & schedule", Icons.Filled.Schedule,
                    if (cfg.wpsPin.isNotBlank()) "WPS PIN: ${cfg.wpsPin}" else null) {
                    SwitchRow("WPS enabled", null, wpsOn) { wpsOn = it }
                    OutlinedButton(
                        enabled = !state.busy,
                        onClick = {
                            scope.launch {
                                state.run {
                                    val code = state.post(
                                        "goform/setWifiWps",
                                        linkedMapOf("action" to "pbc")
                                    )
                                    state.check(code)
                                    "WPS pairing started — press WPS on your device within 2 minutes."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Start WPS pairing") }
                    SwitchRow("Wi-Fi schedule", "Turn radio off at night", schedOn) { schedOn = it }
                    if (schedOn) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Field("Off from", schedStart, { schedStart = it }, Modifier.weight(1f),
                                placeholder = "00:00")
                            Field("Off until", schedEnd, { schedEnd = it }, Modifier.weight(1f),
                                placeholder = "07:00")
                        }
                    }
                }
            }
            RiseIn(300) {
                PrimaryButton("Save Wi-Fi settings", state.busy) {
                    scope.launch {
                        state.run {
                            if (ssid.isBlank() || ssid.length > 32)
                                throw IllegalStateException("SSID must be 1–32 characters.")
                            if (security != "none" && password.length !in 8..63)
                                throw IllegalStateException("Wi-Fi password must be 8–63 characters.")
                            val code = state.post(
                                "goform/setWifi",
                                linkedMapOf(
                                    "module1" to "wifiEn",
                                    "wifiEn" to enabled.toString(),
                                    "module2" to "wifiBasicCfg",
                                    "wifiSSID" to ssid,
                                    "wifiSecurityMode" to security,
                                    "wifiPwd" to password,
                                    "wifiHideSSID" to hide.toString(),
                                    "module3" to "wifiTime",
                                    "wifiTimeEn" to schedOn.toString(),
                                    "wifiTimeClose" to "$schedStart-$schedEnd",
                                    "wifiTimeDate" to "11111111",
                                    "module4" to "wifiWPS",
                                    "wpsEn" to wpsOn.toString(),
                                    "module5" to "wifiAdvCfg",
                                    "wifiMode" to mode,
                                    "wifiChannel" to channel,
                                    "wifiBandwidth" to bandwidth,
                                    "module6" to "wifiPower",
                                    "wifiPower" to if (power == "medium") "normal" else power,
                                    "module7" to "wifiVirSsid",
                                    "multiWifiEnable" to if (guestOn) "1" else "0",
                                    "multiWifiSSID" to guestSsid,
                                    "multiWifiPwd" to guestPass
                                )
                            )
                            state.check(code)
                            val isoCode = state.post(
                                "goform/setNAT",
                                linkedMapOf(
                                    "module1" to "apIsolation",
                                    "apIsolationEn" to isolation.toString()
                                )
                            )
                            state.check(isoCode)
                            state.refreshWifi()
                            "Wi-Fi settings saved. Reconnect if the name/password changed."
                        }
                    }
                }
            }
            if (state.relaySsid.isNotBlank() || state.relayMode != "disabled") {
                RiseIn(360) {
                    SectionCard("Operating mode", Icons.Filled.Router) {
                        InfoRow("Mode", Fmt.mode(state.relayMode))
                        InfoRow("Upstream Wi-Fi", state.relaySsid)
                        InfoRow("Link", state.relayStatus)
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------- Network

@Composable
fun NetworkScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { state.run(showBusy = false) { state.refreshNetwork(); null } }
    val wan = state.wan

    ScreenColumn {
        RiseIn { HeroHeader("Network", "Internet, NAT and port forwarding", null) }
        if (wan == null) {
            LoadingCard("Loading network settings…")
        } else {
            var type by remember(wan) { mutableStateOf(wan.type) }
            var user by remember(wan) { mutableStateOf(wan.pppoeUser) }
            var pass by remember(wan) { mutableStateOf(wan.pppoePass) }
            var ip by remember(wan) { mutableStateOf(wan.ip) }
            var mask by remember(wan) { mutableStateOf(wan.mask) }
            var gw by remember(wan) { mutableStateOf(wan.gateway) }
            var dns1 by remember(wan) { mutableStateOf(wan.dns1) }
            var dns2 by remember(wan) { mutableStateOf(wan.dns2) }
            var macMode by remember(wan) { mutableStateOf(wan.macMode) }
            var macVal by remember(wan) { mutableStateOf(wan.macCurrent.ifBlank { wan.macRouter }) }

            RiseIn(60) {
                SectionCard("Internet (WAN)", Icons.Filled.Public) {
                    DropdownField(
                        "Connection type", type,
                        listOf("dhcp" to "DHCP (automatic)", "pppoe" to "PPPoE", "static" to "Static IP")
                    ) { type = it }
                    if (type == "pppoe") {
                        Field("PPPoE username", user, { user = it })
                        Field("PPPoE password", pass, { pass = it }, password = true)
                    }
                    if (type == "static") {
                        Field("IP address", ip, { ip = it }, keyboardType = KeyboardType.Number)
                        Field("Subnet mask", mask, { mask = it }, keyboardType = KeyboardType.Number)
                        Field("Gateway", gw, { gw = it }, keyboardType = KeyboardType.Number)
                        Field("Primary DNS", dns1, { dns1 = it }, keyboardType = KeyboardType.Number)
                        Field("Secondary DNS", dns2, { dns2 = it }, keyboardType = KeyboardType.Number)
                    }
                    DropdownField(
                        "MAC clone", macMode,
                        listOf("default" to "Router MAC", "clone" to "Clone this device", "manual" to "Manual")
                    ) { macMode = it }
                    if (macMode == "manual") Field("WAN MAC", macVal, { macVal = it })
                    InfoRow("Hardware MAC", wan.macRouter)
                    PrimaryButton("Save internet settings", state.busy) {
                        scope.launch {
                            state.run {
                                val mac = when (macMode) {
                                    "clone" -> wan.macHost
                                    "manual" -> Fmt.normMac(macVal)
                                    else -> wan.macRouter
                                }
                                val code = state.post(
                                    "goform/setWAN",
                                    linkedMapOf(
                                        "module1" to "wanBasicCfg",
                                        "module2" to "wanAdvCfg",
                                        "wanType" to type,
                                        "wanPPPoEUser" to user,
                                        "wanPPPoEPwd" to pass,
                                        "wanIP" to ip.trim(),
                                        "wanMask" to mask.trim(),
                                        "wanGateway" to gw.trim(),
                                        "wanDns1" to dns1.trim(),
                                        "wanDns2" to dns2.trim(),
                                        "wanServerName" to "",
                                        "wanServiceName" to ""
                                    )
                                )
                                state.check(code)
                                val code2 = state.post(
                                    "goform/setSysTools",
                                    linkedMapOf(
                                        "module1" to "wanAdvCfg",
                                        "wanServerName" to "",
                                        "wanServiceName" to "",
                                        "wanMTU" to if (type == "pppoe") "1492" else "1500",
                                        "macClone" to macMode,
                                        "wanMAC" to mac,
                                        "wanSpeed" to "auto"
                                    )
                                )
                                val msg = state.check(code2)
                                state.refreshNetwork()
                                msg
                            }
                        }
                    }
                }
            }

            // Port forwarding
            var pfName by remember { mutableStateOf("") }
            var pfExt by remember { mutableStateOf("") }
            var pfIp by remember { mutableStateOf("") }
            var pfInt by remember { mutableStateOf("") }
            var pfProto by remember { mutableStateOf("both") }
            RiseIn(120) {
                SectionCard("Port forwarding", Icons.Filled.Router,
                    "${state.portRules.size} rule(s)") {
                    state.portRules.forEachIndexed { idx, rule ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rule.name.ifBlank { "Rule ${idx + 1}" },
                                    fontWeight = FontWeight.Bold, color = Ink)
                                Text(
                                    "${rule.externalPort} → ${rule.internalIp}:${rule.internalPort} " +
                                        rule.protocol.uppercase(),
                                    color = Muted, style = MaterialTheme.typography.bodySmall
                                )
                            }
                            TextButton(
                                enabled = !state.busy,
                                onClick = {
                                    scope.launch {
                                        state.run {
                                            val next = state.portRules.toMutableList()
                                                .also { it.removeAt(idx) }
                                            val code = state.post(
                                                "goform/setNAT",
                                                linkedMapOf(
                                                    "module1" to "portList",
                                                    "portList" to PortRule.encode(next)
                                                )
                                            )
                                            val msg = state.check(code)
                                            state.refreshNetwork()
                                            msg
                                        }
                                    }
                                }
                            ) { Text("Remove", color = BrandRed) }
                        }
                    }
                    Field("Rule name", pfName, { pfName = it }, placeholder = "e.g. Game server")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field("External port", pfExt, { pfExt = it.filter { c -> c.isDigit() } },
                            Modifier.weight(1f), keyboardType = KeyboardType.Number)
                        Field("Internal port", pfInt, { pfInt = it.filter { c -> c.isDigit() } },
                            Modifier.weight(1f), keyboardType = KeyboardType.Number)
                    }
                    Field("Internal IP", pfIp, { pfIp = it }, keyboardType = KeyboardType.Number,
                        placeholder = "192.168.1.100")
                    DropdownField(
                        "Protocol", pfProto,
                        listOf("both" to "TCP + UDP", "tcp" to "TCP", "udp" to "UDP")
                    ) { pfProto = it }
                    PrimaryButton("Add rule", state.busy) {
                        scope.launch {
                            state.run {
                                if (!Fmt.isIp(pfIp.trim()))
                                    throw IllegalStateException("Enter a valid internal IP.")
                                val ext = pfExt.toIntOrNull(); val intp = pfInt.toIntOrNull()
                                if (ext == null || ext !in 1..65535 || intp == null || intp !in 1..65535)
                                    throw IllegalStateException("Ports must be 1–65535.")
                                if (state.portRules.size >= 16)
                                    throw IllegalStateException("Maximum 16 port forwarding rules.")
                                val next = state.portRules + PortRule(
                                    pfName.trim(), pfIp.trim(), intp.toString(), ext.toString(), pfProto
                                )
                                val code = state.post(
                                    "goform/setNAT",
                                    linkedMapOf(
                                        "module1" to "portList",
                                        "portList" to PortRule.encode(next)
                                    )
                                )
                                val msg = state.check(code)
                                pfName = ""; pfExt = ""; pfIp = ""; pfInt = ""
                                state.refreshNetwork()
                                msg
                            }
                        }
                    }
                }
            }

            var dmzOn by remember(state.dmzEnabled) { mutableStateOf(state.dmzEnabled) }
            var dmzIp by remember(state.dmzIp) { mutableStateOf(state.dmzIp) }
            var upnpOn by remember(state.upnpEnabled) { mutableStateOf(state.upnpEnabled) }
            RiseIn(180) {
                SectionCard("DMZ & UPnP", Icons.Filled.Settings) {
                    SwitchRow("DMZ host", "Expose one device to the internet", dmzOn) { dmzOn = it }
                    if (dmzOn) Field("DMZ IP", dmzIp, { dmzIp = it },
                        keyboardType = KeyboardType.Number)
                    SwitchRow("UPnP", "Let apps open ports automatically", upnpOn) { upnpOn = it }
                    PrimaryButton("Save DMZ / UPnP", state.busy) {
                        scope.launch {
                            state.run {
                                if (dmzOn && !Fmt.isIp(dmzIp.trim()))
                                    throw IllegalStateException("Enter a valid DMZ IP.")
                                val code = state.post(
                                    "goform/setNAT",
                                    linkedMapOf(
                                        "module1" to "dmz",
                                        "dmzEn" to dmzOn.toString(),
                                        "dmzHostIP" to dmzIp.trim(),
                                        "module2" to "upnp",
                                        "upnpEn" to upnpOn.toString()
                                    )
                                )
                                val msg = state.check(code)
                                state.refreshNetwork()
                                msg
                            }
                        }
                    }
                }
            }

            var ddnsOn by remember(state.ddnsEnabled) { mutableStateOf(state.ddnsEnabled) }
            var ddnsSrv by remember(state.ddnsServer) { mutableStateOf(state.ddnsServer) }
            var ddnsHost by remember(state.ddnsDomain) { mutableStateOf(state.ddnsDomain) }
            var ddnsUser by remember(state.ddnsUser) { mutableStateOf(state.ddnsUser) }
            var ddnsPass by remember(state.ddnsPass) { mutableStateOf(state.ddnsPass) }
            RiseIn(240) {
                SectionCard("Dynamic DNS", Icons.Filled.Dns) {
                    SwitchRow("DDNS enabled", null, ddnsOn) { ddnsOn = it }
                    if (ddnsOn) {
                        Field("Provider", ddnsSrv, { ddnsSrv = it }, placeholder = "e.g. noip.com")
                        Field("Hostname", ddnsHost, { ddnsHost = it })
                        Field("Username", ddnsUser, { ddnsUser = it })
                        Field("Password", ddnsPass, { ddnsPass = it }, password = true)
                    }
                    PrimaryButton("Save DDNS", state.busy) {
                        scope.launch {
                            state.run {
                                val code = state.post(
                                    "goform/setNAT",
                                    linkedMapOf(
                                        "module1" to "ddns",
                                        "ddnsEn" to ddnsOn.toString(),
                                        "ddnsServer" to ddnsSrv.trim(),
                                        "ddnsDomain" to ddnsHost.trim(),
                                        "ddnsUser" to ddnsUser.trim(),
                                        "ddnsPwd" to ddnsPass
                                    )
                                )
                                val msg = state.check(code)
                                state.refreshNetwork()
                                msg
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ System

@Composable
fun SystemScreen(state: AppState, onLogout: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(Unit) { state.run(showBusy = false) { state.refreshSystem(); null } }
    val lan = state.lan
    var confirm by remember { mutableStateOf<String?>(null) }

    val fwPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                state.run {
                    val bytes = readUri(context, uri)
                        ?: throw IllegalStateException("Could not read the selected file.")
                    if (bytes.size > 1024 * 1024)
                        throw IllegalStateException("Image exceeds 1 MiB flash capacity.")
                    val code = withContext(Dispatchers.IO) {
                        state.api.uploadFile("cgi-bin/upgrade", "upgradeFile", "firmware.bin", bytes)
                    }
                    if (code == "100") "Firmware flashing — do not unplug power. Reconnect in about a minute."
                    else throw IllegalStateException(RouterApi.errMessage(code))
                }
            }
        }
    }
    val cfgPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                state.run {
                    val bytes = readUri(context, uri)
                        ?: throw IllegalStateException("Could not read the selected file.")
                    val code = withContext(Dispatchers.IO) {
                        state.api.uploadFile("cgi-bin/UploadCfg", "inportFile", "RouterCfm.cfg", bytes)
                    }
                    state.check(code)
                    "Configuration restored — router rebooting."
                }
            }
        }
    }

    ScreenColumn {
        RiseIn {
            HeroHeader(
                "System",
                if (state.softVersion.isBlank()) state.host else "Firmware ${state.softVersion}",
                null
            )
        }
        RiseIn(30) {
            SectionCard("App theme", Icons.Filled.Settings, "10 designs — saved on this phone") {
                ThemePicker(state.themeName) { state.setTheme(it) }
            }
        }
        if (lan == null) {
            LoadingCard("Loading system settings…")
        } else {
            var lanIp by remember(lan) { mutableStateOf(lan.ip) }
            var lanMask by remember(lan) { mutableStateOf(lan.mask) }
            var dhcpOn by remember(lan) { mutableStateOf(lan.dhcpEnabled) }
            var poolStart by remember(lan) { mutableStateOf(lan.poolStart) }
            var poolEnd by remember(lan) { mutableStateOf(lan.poolEnd) }
            var dns1 by remember(lan) { mutableStateOf(lan.dns1) }
            var dns2 by remember(lan) { mutableStateOf(lan.dns2) }

            RiseIn(60) {
                SectionCard("LAN & DHCP", Icons.Filled.Router,
                    "AdGuard DNS: 94.140.14.14 / 94.140.15.15 blocks ads network-wide") {
                    if (!lan.loaded) Text(
                        "LAN settings could not be loaded — saving is disabled to avoid overwriting them.",
                        color = BrandRed
                    )
                    Field("Router IP", lanIp, { lanIp = it }, keyboardType = KeyboardType.Number)
                    Field("Subnet mask", lanMask, { lanMask = it }, keyboardType = KeyboardType.Number)
                    SwitchRow("DHCP server", null, dhcpOn) { dhcpOn = it }
                    if (dhcpOn) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Field("Pool start", poolStart, { poolStart = it },
                                Modifier.weight(1f), keyboardType = KeyboardType.Number)
                            Field("Pool end", poolEnd, { poolEnd = it },
                                Modifier.weight(1f), keyboardType = KeyboardType.Number)
                        }
                    }
                    Field("Primary DNS", dns1, { dns1 = it }, keyboardType = KeyboardType.Number,
                        placeholder = "94.140.14.14")
                    Field("Secondary DNS", dns2, { dns2 = it }, keyboardType = KeyboardType.Number,
                        placeholder = "94.140.15.15")
                    PrimaryButton("Save LAN / DNS", state.busy, enabled = lan.loaded) {
                        scope.launch {
                            state.run {
                                if (!Fmt.isIp(lanIp.trim()))
                                    throw IllegalStateException("Invalid router IP.")
                                if (dns1.isNotBlank() && !Fmt.isIp(dns1.trim()))
                                    throw IllegalStateException("Invalid primary DNS.")
                                if (dns2.isNotBlank() && !Fmt.isIp(dns2.trim()))
                                    throw IllegalStateException("Invalid secondary DNS.")
                                val payload = linkedMapOf(
                                    "module1" to "lanCfg",
                                    "lanIP" to lanIp.trim(),
                                    "lanMask" to lanMask.trim(),
                                    "dhcpEn" to dhcpOn.toString(),
                                    "lanDns1" to dns1.trim().ifBlank { lanIp.trim() },
                                    "lanDns2" to dns2.trim()
                                )
                                if (dhcpOn) {
                                    payload["lanDhcpStartIP"] = poolStart.trim()
                                    payload["lanDhcpEndIP"] = poolEnd.trim()
                                }
                                // Same fallback as the web console (v1.1.0 fix).
                                var code = state.post("goform/setSysTools", payload)
                                if (code.isEmpty()) code = state.post("goform/setNAT", payload)
                                val msg = state.check(code)
                                state.refreshSystem()
                                msg
                            }
                        }
                    }
                }
            }

            var oldPass by remember { mutableStateOf("") }
            var newPass by remember { mutableStateOf("") }
            var confirmPass by remember { mutableStateOf("") }
            RiseIn(120) {
                SectionCard("Admin password", Icons.Filled.Lock) {
                    if (state.hasPassword)
                        Field("Current password", oldPass, { oldPass = it }, password = true)
                    Field("New password", newPass, { newPass = it }, password = true)
                    Field("Confirm new password", confirmPass, { confirmPass = it }, password = true)
                    PrimaryButton("Change password", state.busy) {
                        scope.launch {
                            state.run {
                                if (newPass.length !in 4..32)
                                    throw IllegalStateException("Password must be 4–32 characters.")
                                if (newPass != confirmPass)
                                    throw IllegalStateException("Passwords do not match.")
                                val payload = linkedMapOf(
                                    "module1" to "loginAuth",
                                    "newPwd" to TendaCrypto.base64Utf8(newPass)
                                )
                                if (state.hasPassword)
                                    payload["oldPwd"] = TendaCrypto.base64Utf8(oldPass)
                                val code = state.post("goform/setSysTools", payload)
                                val msg = state.check(code)
                                oldPass = ""; newPass = ""; confirmPass = ""
                                msg
                            }
                        }
                    }
                }
            }

            RiseIn(180) {
                SectionCard("Backup & firmware", Icons.Filled.CloudDownload,
                    "Back up your config before flashing") {
                    OutlinedButton(
                        enabled = !state.busy,
                        onClick = {
                            scope.launch {
                                state.run {
                                    val bytes = withContext(Dispatchers.IO) {
                                        state.api.downloadBytes("cgi-bin/DownloadCfg/RouterCfm.cfg")
                                    }
                                    val file = saveToDownloads(context, "RouterCfm.cfg", bytes)
                                    "Config saved to ${file.absolutePath}"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Download config backup (.cfg)") }
                    OutlinedButton(
                        enabled = !state.busy,
                        onClick = { cfgPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Restore config (.cfg)") }
                    OutlinedButton(
                        enabled = !state.busy,
                        onClick = { fwPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Flash firmware (.bin)") }
                }
            }

            RiseIn(240) {
                SectionCard("System log", Icons.Filled.Settings) {
                    if (state.syslog.isNotBlank()) {
                        Text(
                            state.syslog.takeLast(4000),
                            style = MaterialTheme.typography.bodySmall, color = Muted
                        )
                    }
                    OutlinedButton(
                        enabled = !state.busy,
                        onClick = {
                            scope.launch {
                                state.run {
                                    state.syslog = withContext(Dispatchers.IO) {
                                        state.api.getText(
                                            "cgi-bin/DownloadSyslog/RouterSystem.log?random=" +
                                                Math.random()
                                        )
                                    }
                                    "Log loaded."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Load system log") }
                }
            }

            RiseIn(300) {
                SectionCard("Danger zone", Icons.Filled.RestartAlt) {
                    OutlinedButton(
                        enabled = !state.busy,
                        onClick = { confirm = "reboot" },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Reboot router") }
                    Button(
                        enabled = !state.busy,
                        onClick = { confirm = "reset" },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandRed),
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Factory reset") }
                    TextButton(
                        enabled = !state.busy,
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { state.api.logout() }
                                state.loggedIn = false
                                onLogout()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Sign out") }
                }
            }
        }
    }

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (action == "reboot") "Reboot router?" else "Factory reset?") },
            text = {
                Text(
                    if (action == "reboot") "All devices will disconnect for about 35 seconds."
                    else "All settings will be erased. This cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = BrandRed),
                    onClick = {
                        confirm = null
                        scope.launch {
                            state.run {
                                val code = if (action == "reboot") {
                                    state.post(
                                        "goform/sysReboot",
                                        linkedMapOf("module1" to "sysOperate", "action" to "reboot")
                                    )
                                } else {
                                    state.post(
                                        "goform/sysRestore",
                                        linkedMapOf("module1" to "sysOperate", "action" to "restore")
                                    )
                                }
                                state.check(code)
                                "Router is restarting — reconnect in about 35 seconds."
                            }
                        }
                    }
                ) { Text(if (action == "reboot") "Reboot" else "Reset") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }
        )
    }
}

private fun readUri(context: Context, uri: Uri): ByteArray? =
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }

private fun saveToDownloads(context: Context, name: String, bytes: ByteArray): File {
    @Suppress("DEPRECATION")
    val dir = android.os.Environment.getExternalStoragePublicDirectory(
        android.os.Environment.DIRECTORY_DOWNLOADS
    )
    val targetDir = if (dir != null && (dir.exists() || dir.mkdirs())) dir
    else context.getExternalFilesDir(null) ?: context.filesDir
    val file = File(targetDir, name)
    file.writeBytes(bytes)
    return file
}

@Composable
private fun MapNode(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    sub: String,
    active: Boolean
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(56.dp).clip(CircleShape)
                .background(if (active) SoftTint else SoftBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = if (active) BrandRed else Muted,
                modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontWeight = FontWeight.Bold, color = Ink,
            style = MaterialTheme.typography.bodySmall)
        Text(sub, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MapLink(active: Boolean) {
    Box(
        Modifier.width(34.dp).height(3.dp).clip(RoundedCornerShape(3.dp))
            .background(if (active) BrandRed else Muted.copy(alpha = 0.35f))
    )
}
