/* Tenda F6 Minimal OS console (vanilla ES5). Created by Ruhul Amin Bokshi.
   Security: never use innerHTML/eval; router strings go via textContent/value only. */
(function () {
  "use strict";
  var LOGIN_DOMAIN = "__LOGIN_DOMAIN__";
  var TABS = ["status", "devices", "wan", "wifi", "system"];
  var state = {
    tab: "status",
    timer: null,
    autoRefresh: true,
    hasPwd: true,
    relayMode: "disabled",
    wanAdv: {},
    lanCfg: {},
    qosOnline: [],
    qosBlocked: [],
    qosMe: "",
    qosSort: { key: "ip", asc: true },
    staticList: [],
    portList: [],
    macFilterList: [],
    macOnlineList: [],
    localHostMac: "",
    parentList: [],
    parentUrls: [],
    parentDate: "01111111",
    scanSelected: null,
    dirtyPanels: {},
    inFlight: {},
    modalOnOk: null,
    modalReturnFocus: null,
    loginSalt: ""
  };
  // Verified stock index.js statusMsg dictionary
  var WAN_MSG = {
    "0001": "WAN cable unplugged",
    "0002": "Disconnected from Internet",
    "0003": "Connecting to upstream network…",
    "0004": "Connected — no Internet access detected",
    "0005": "Internet Online",
    "0101": "WAN cable unplugged",
    "0102": "Static IP offline",
    "0103": "Applying Static IP…",
    "0104": "Static IP active — gateway unreachable",
    "0105": "Internet Online (Static IP)",
    "0201": "WAN cable unplugged",
    "0202": "DHCP disconnected",
    "0203": "Requesting IP from upstream DHCP as \"router\"…",
    "0204": "DHCP lease acquired — no Internet access",
    "0205": "No DHCP response from upstream",
    "0206": "Internet Online (DHCP)",
    "0301": "WAN cable unplugged",
    "0302": "PPPoE disconnected",
    "0303": "Dialing PPPoE…",
    "0304": "PPPoE connected — no Internet route",
    "0305": "PPPoE authentication failed",
    "0306": "PPPoE server not responding",
    "0307": "Internet Online (PPPoE)",
    "0603": "Bridging to main Wi-Fi…",
    "0604": "Bridged to main Wi-Fi — no Internet",
    "0605": "Internet Online (Bridge Mode)",
    "0607": "Upstream Wi-Fi password incorrect",
    "0703": "Connecting to main Wi-Fi as \"router\"…",
    "0704": "WISP linked — waiting for Internet",
    "0705": "Internet Online (Private WISP Router)",
    "0706": "Upstream DHCP conflict",
    "0707": "Main Wi-Fi password incorrect"
  };
  // Human-friendly Mbps presets mapped to eCos KB/s values (38528 = Unlimited in stock net-control.js)
  var SPEED_PRESETS = [
    ["", "Unlimited"],
    ["128", "1 Mbps (128 KB/s)"],
    ["256", "2 Mbps (256 KB/s)"],
    ["640", "5 Mbps (640 KB/s)"],
    ["1280", "10 Mbps (1.25 MB/s)"],
    ["2560", "20 Mbps (2.5 MB/s)"],
    ["6400", "50 Mbps (6.25 MB/s)"],
    ["custom", "Custom (KB/s)…"]
  ];
    function $(id) {
    return document.getElementById(id);
  }
  function setHidden(el, hide) {
    if (!el) return;
    if (hide) {
      el.classList.add("hide");
      el.hidden = true;
      el.setAttribute("aria-hidden", "true");
    } else {
      el.classList.remove("hide");
      el.hidden = false;
      el.removeAttribute("aria-hidden");
    }
  }
  function safeEl(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined && text !== null) e.textContent = String(text);
    return e;
  }
  function clearEl(el) {
    if (!el) return;
    while (el.firstChild) el.removeChild(el.firstChild);
  }
  function renderStats(dlEl, items) {
    if (!dlEl) return;
    clearEl(dlEl);
    var tpl = $("tpl-stat");
    for (var i = 0; i < items.length; i++) {
      var it = items[i];
      if (it.hide) continue;
      var node, dt, dd;
      if (tpl && tpl.content && tpl.content.firstElementChild) {
        node = tpl.content.firstElementChild.cloneNode(true);
        dt = node.querySelector("dt");
        dd = node.querySelector("dd");
      } else {
        node = safeEl("div", "stat");
        dt = safeEl("dt");
        dd = safeEl("dd");
        node.appendChild(dt);
        node.appendChild(dd);
      }
      dt.textContent = it.label;
      if (it.cls) dd.className = it.cls;
      if (it.id) dd.id = it.id;
      if (it.skeleton) {
        dd.appendChild(safeEl("span", "skel"));
      } else {
        dd.textContent = it.value != null && it.value !== "" ? String(it.value) : "-";
      }
      dlEl.appendChild(node);
    }
  }
    var toastTimer = null;
  function toast(msg, kind) {
    var t = $("toast");
    if (!t) return;
    var isErr = kind === "err";
    t.setAttribute("role", isErr ? "alert" : "status");
    t.setAttribute("aria-live", isErr ? "assertive" : "polite");
    t.textContent = msg;
    t.className = "toast " + (kind || "");
    setHidden(t, false);
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      setHidden(t, true);
    }, 4000);
  }
    function isIp(s) {
    if (!/^(\d{1,3}\.){3}\d{1,3}$/.test(s || "")) return false;
    var p = s.split(".");
    for (var i = 0; i < 4; i++) {
      var n = parseInt(p[i], 10);
      if (isNaN(n) || n < 0 || n > 255) return false;
    }
    return p[0] !== "0" && p[0] !== "127" && parseInt(p[0], 10) < 224;
  }
  function ipToInt(ip) {
    var p = ip.split(".");
    return (((parseInt(p[0], 10) << 24) >>> 0) + ((parseInt(p[1], 10) << 16) >>> 0) + ((parseInt(p[2], 10) << 8) >>> 0) + (parseInt(p[3], 10) >>> 0)) >>> 0;
  }
  function isSameSubnet(ipA, ipB, mask) {
    if (!isIp(ipA) || !isIp(ipB) || !/^(\d{1,3}\.){3}\d{1,3}$/.test(mask || "")) return false;
    var m = ipToInt(mask);
    return ((ipToInt(ipA) & m) >>> 0) === ((ipToInt(ipB) & m) >>> 0);
  }
  function isHostInSubnet(ip, mask) {
    var a = ipToInt(ip), m = ipToInt(mask);
    var net = (a & m) >>> 0;
    var bcast = (net | (~m >>> 0)) >>> 0;
    return a > net && a < bcast;
  }
  function isMac(s) {
    if (!/^([0-9a-fA-F]{2}[:\-]){5}[0-9a-fA-F]{2}$/.test(s || "")) return false;
    var firstByte = parseInt(s.slice(0, 2), 16);
    return (firstByte & 1) === 0;
  }
  function normMac(s) {
    return (s || "").replace(/-/g, ":").toUpperCase();
  }
  function isWpa(s) {
    return (/^[ -~]{8,63}$/.test(s) || /^[0-9a-fA-F]{64}$/.test(s));
  }
  function isSsid(s) {
    return typeof s === "string" && s.trim().length >= 1 && s.length <= 32 && !/[\r\n\0]/.test(s);
  }
  function isTimeHHMM(s) {
    return /^([01]\d|2[0-3]):[0-5]\d$/.test(s || "");
  }
  function setFieldErr(inputId, msg) {
    var inp = $(inputId);
    var err = $("err-" + inputId);
    if (inp) {
      if (msg) { inp.classList.add("invalid"); inp.setAttribute("aria-invalid", "true"); }
      else { inp.classList.remove("invalid"); inp.removeAttribute("aria-invalid"); }
    }
    if (err) err.textContent = msg || "";
    return !msg;
  }
  function fmtSpeed(v) {
    var kb = parseFloat(v) || 0;
    if (kb >= 1024) return (kb / 1024).toFixed(2) + " MB/s";
    return kb.toFixed(1) + " KB/s";
  }
  function fmtTime(sec) {
    var s = parseInt(sec, 10) || 0;
    var d = Math.floor(s / 86400); s %= 86400;
    var h = Math.floor(s / 3600); s %= 3600;
    var m = Math.floor(s / 60); s %= 60;
    return (d ? d + "d " : "") + (h ? h + "h " : "") + (m ? m + "m " : "") + s + "s";
  }
  function fmtMode(m) {
    if (m === "client+ap") return "Bridge Repeater";
    if (m === "wisp") return "Private WISP";
    if (m === "ap") return "Bridge AP";
    return "Private Router";
  }
  function syncModeHeaders() {
    var txt = fmtMode(state.relayMode);
    if ($("hdr-mode")) $("hdr-mode").textContent = txt;
    if ($("hdr-mode-mob")) $("hdr-mode-mob").textContent = txt;
    var isBridge = state.relayMode === "client+ap" || state.relayMode === "ap";
    setHidden($("stealth-promo-bar"), !isBridge);
    if ($("btn-stealth-wisp")) $("btn-stealth-wisp").textContent = state.relayMode === "ap" ? "Hide Devices as \"router\" (Standard WAN Router)" : "Hide Devices as \"router\" (Enable WISP)";
    setHidden($("stealth-active-bar"), isBridge);
    setHidden($("t-wan"), isBridge);
  }
  function formEncode(obj) {
    var out = [];
    for (var k in obj) {
      if (Object.prototype.hasOwnProperty.call(obj, k)) {
        out.push(encodeURIComponent(k) + "=" + encodeURIComponent(obj[k] == null ? "" : obj[k]));
      }
    }
    return out.join("&");
  }
    function setBusy(btn, busy) {
    if (!btn) return;
    btn.disabled = !!busy;
    if (busy) btn.setAttribute("aria-busy", "true");
    else btn.removeAttribute("aria-busy");
  }
  function showInlineLogin(msg) {
    setHidden($("app-shell"), true);
    setHidden($("login-screen"), false);
    $("login-error").textContent = msg || "";
    xhrRaw("GET", "goform/getstok?random=" + Math.random(), null, null, function (txt) {
      try {
        var d = JSON.parse(txt);
        state.loginSalt = (d && d.random) || "";
        if (state.loginSalt) MinCrypto.setRandom(state.loginSalt);
      } catch (e) {}
    });
  }
  function xhrRaw(method, url, body, contentType, onOk, onErr, onProgress) {
    var xhr = new XMLHttpRequest();
    xhr.open(method, url, true);
    xhr.withCredentials = true;
    if (contentType) xhr.setRequestHeader("Content-Type", contentType);
    if (onProgress && xhr.upload) {
      xhr.upload.onprogress = function (ev) {
        if (ev.lengthComputable) onProgress(Math.round((ev.loaded / ev.total) * 100));
      };
    }
    xhr.onreadystatechange = function () {
      if (xhr.readyState !== 4) return;
      if (xhr.status >= 200 && xhr.status < 400) {
        if (onOk) onOk(xhr.responseText || "");
      } else {
        if (onErr) onErr(xhr.status || 0);
      }
    };
    xhr.onerror = function () { if (onErr) onErr(0); };
    xhr.send(body || null);
  }
  function apiGet(url, onOk, onErr) {
    xhrRaw("GET", url, null, null, function (txt) {
      if (txt.indexOf("<!DOCTYPE") !== -1 || txt.indexOf("<html") !== -1) {
        showInlineLogin("Session timed out. Please unlock the console.");
        return;
      }
      try {
        var data = JSON.parse(txt);
        if (onOk) onOk(data);
      } catch (e) {
        if (onErr) onErr(e);
      }
    }, onErr);
  }
  function apiPost(key, btn, url, obj, onDone) {
    if (state.inFlight[key]) return;
    state.inFlight[key] = true;
    setBusy(btn, true);
    var encoded = MinCrypto.encodePostBody(formEncode(obj));
    xhrRaw("POST", url, encoded, "application/x-www-form-urlencoded", function (txt) {
      state.inFlight[key] = false;
      setBusy(btn, false);
      if (txt.indexOf("<!DOCTYPE") !== -1 || txt.indexOf("<html") !== -1) {
        showInlineLogin("Session timed out. Please unlock the console.");
        return;
      }
      var res;
      try { res = JSON.parse(txt); } catch (e) { res = { errCode: "", raw: txt.slice(0, 80) }; }
      if (onDone) onDone(res);
    }, function (status) {
      state.inFlight[key] = false;
      setBusy(btn, false);
      if (status === 401 || status === 403) {
        showInlineLogin("Session rejected by router (HTTP " + status + "). Please sign in again.");
      } else {
        toast("Router request failed" + (status ? " (HTTP " + status + ")" : " (network error)") + ".", "err");
      }
    });
  }
  function waitForMinimalOsAndNavigate(targetHost, delayMs) {
    var candidates = [];
    if (targetHost) {
      candidates.push("http://" + targetHost);
    }
    candidates.push(".");
    candidates.push("http://192.168.2.1");
    candidates.push("http://" + LOGIN_DOMAIN);
    setTimeout(function () {
      var tries = 0;
      var done = false;
      var poll = setInterval(function () {
        if (done) return;
        tries++;
        for (var i = 0; i < candidates.length; i++) {
          (function (base) {
            xhrRaw("GET", base + "/manifest.json?t=" + Date.now(), null, null, function (txt) {
              if (!done && txt && txt.indexOf("CustomWiFi") !== -1) {
                done = true;
                clearInterval(poll);
                location.href = base + "/login.html";
              }
            });
          })(candidates[i]);
        }
        if (tries >= 24 && !done) {
          done = true;
          clearInterval(poll);
          location.href = targetHost ? ("http://" + targetHost + "/login.html") : "./login.html";
        }
      }, 2000);
    }, delayMs);
  }
  function handleSaveResp(res, panelId, onOk, nextHost) {
    var code = String(res && res.errCode != null ? res.errCode : "-1");
    if (code === "0") {
      if (panelId) state.dirtyPanels[panelId] = false;
      toast("Changes applied.", "ok");
      if (onOk) onOk();
    } else if (code === "100") {
      if (panelId) state.dirtyPanels[panelId] = false;
      toast("Router rebooting… reconnecting automatically when online (~35s).", "ok");
      waitForMinimalOsAndNavigate(nextHost || "", 30000);
    } else if (code === "101") {
      showInlineLogin("Session expired. Please sign in again.");
    } else if (code === "2") {
      setFieldErr("sys-old-pwd", "Current password is incorrect.");
      toast("Current password is incorrect.", "err");
    } else if (code === "3") {
      toast("Password cannot be empty.", "err");
    } else if (code === "" || code === "-1") {
      toast("Router did not confirm this change (empty response). Settings may not be saved.", "err");
    } else {
      toast("Operation failed (code " + code + ").", "err");
    }
  }
    function openModal(opts) {
    var backdrop = $("modal-confirm");
    state.modalReturnFocus = document.activeElement;
    state.modalOnOk = opts.onConfirm || null;
    $("modal-title").textContent = opts.title || "Confirm Action";
    $("modal-msg").textContent = opts.message || "";
    var okBtn = $("modal-ok");
    var cancelBtn = $("modal-cancel");
    okBtn.textContent = opts.okLabel || "Confirm";
    okBtn.className = "btn " + (opts.danger === false ? "" : "danger");
    cancelBtn.textContent = opts.cancelLabel || "Cancel";
    var typeWrap = $("modal-type-wrap");
    var typeIn = $("modal-type-in");
    typeIn.value = "";
    if (opts.requireWord) {
      $("modal-type-lbl").textContent = 'Type "' + opts.requireWord + '" to confirm:';
      setHidden(typeWrap, false);
      okBtn.disabled = true;
      typeIn.oninput = function () {
        okBtn.disabled = typeIn.value.trim().toUpperCase() !== opts.requireWord;
      };
    } else {
      setHidden(typeWrap, true);
      okBtn.disabled = false;
      typeIn.oninput = null;
    }
    setHidden(backdrop, false);
    if (opts.requireWord) typeIn.focus();
    else cancelBtn.focus();
  }
  function closeModal() {
    setHidden($("modal-confirm"), true);
    state.modalOnOk = null;
    if (state.modalReturnFocus && state.modalReturnFocus.focus) {
      state.modalReturnFocus.focus();
    }
  }
    function requestTabSwitch(targetTab, after) {
    if (targetTab === state.tab) { if (after) after(); return; }
    if (state.dirtyPanels[state.tab]) {
      openModal({
        title: "Unsaved Changes",
        message: "You have unsaved edits on this page. Discard them and switch pages?",
        okLabel: "Discard Edits",
        cancelLabel: "Stay Here",
        danger: true,
        onConfirm: function () {
          state.dirtyPanels[state.tab] = false;
          activateTab(targetTab);
          if (after) after();
        }
      });
      return;
    }
    activateTab(targetTab);
    if (after) after();
  }
  /* Feature Hub: tab|anchor|title|description + search keywords */
  var FEATURES = [
    "devices|f-qos|Clients & Speed Limits|QoS per-device Mbps rename block live traffic",
    "devices|f-static|Static IP Reservations|DHCP fixed IP lease pin device",
    "devices|blk-card|Blocked Devices|blacklist unblock banned MAC",
    "wan|f-wan|Internet (WAN)|PPPoE static IP DHCP MAC clone MTU uplink",
    "wan|f-portfwd|Port Forwarding|virtual server open port NAT rule",
    "wan|f-nat|UPnP & DMZ|automatic port mapping DMZ host",
    "wan|f-ddns|Dynamic DNS (DDNS)|no-ip dyndns domain hostname",
    "wifi|f-wifi|Wi-Fi Name & Password|SSID security channel bandwidth power hide isolation",
    "wifi|sec-guest|Guest Wi-Fi|guest SSID VAP visitors separate network",
    "wifi|sec-wps|WPS Pairing|push button PIN connect",
    "wifi|sec-schedule|Wi-Fi Schedule|quiet hours radio off timer",
    "wifi|f-relay|Operating Mode|WISP repeater access point AP bridge scan uplink",
    "system|f-lan|LAN, DHCP & DNS|router IP subnet pool DNS server adblock",
    "system|f-pwd|Admin Password|login password security",
    "system|f-fw|MAC Filter & Firewall|whitelist blacklist block WAN ping",
    "system|f-parent|Parental Control|time schedule domain filter website block",
    "system|f-time|Time Zone & Clock|timezone NTP auto maintenance reboot schedule",
    "system|sec-syslog|System Log|syslog events download log",
    "system|f-fw-upg|Backup & Restore Config|download upload cfg settings file",
    "system|f-fw-upg|Firmware, Reboot & Reset|upgrade flash bin reboot factory reset",
    "quickset|./quickset.html|Quick Setup Wizard|guided first setup"
  ];
  function gotoFeature(tab, anchor, focusId) {
    if (tab === "quickset") { location.href = anchor; return; }
    var go = function () {
      setTimeout(function () {
        var el = $(anchor);
        if (!el || el.hidden) {
          toast("That section is unavailable in the current mode.", "err");
          el = $("h-" + tab);
        }
        if (el && el.scrollIntoView) el.scrollIntoView({ behavior: "smooth", block: "start" });
        if (el && el.classList) {
          el.classList.add("flash");
          setTimeout(function () { el.classList.remove("flash"); }, 1600);
        }
        if (focusId && $(focusId)) $(focusId).focus();
      }, 60);
    };
    if (state.tab === tab) go(); else requestTabSwitch(tab, go);
  }
  document.querySelectorAll(".nav-goto").forEach(function (b) {
    b.onclick = function () { gotoFeature(b.dataset.tab, b.dataset.anchor); };
  });
  function renderHub() {
    var q = ($("hub-search").value || "").toLowerCase(), grid = $("hub-grid"), shown = 0;
    clearEl(grid);
    FEATURES.forEach(function (f) {
      var p = f.split("|");
      if (q && f.toLowerCase().indexOf(q) === -1) return;
      shown++;
      var b = safeEl("button", "hub-tile");
      b.type = "button";
      b.appendChild(safeEl("b", null, p[2]));
      b.appendChild(safeEl("span", null, p[3]));
      b.onclick = function () { gotoFeature(p[0], p[1]); };
      grid.appendChild(b);
    });
    setHidden($("hub-empty"), shown > 0);
  }
  function stopPolling() {
    clearInterval(state.timer);
    state.timer = null;
  }
  function startPolling() {
    stopPolling();
    if (!state.autoRefresh || document.hidden) return;
    if (state.tab === "status") {
      state.timer = setInterval(loadStatus, 3000);
    } else if (state.tab === "devices") {
      state.timer = setInterval(function () {
        if (!state.dirtyPanels.devices) loadDevices(false);
      }, 4500);
    }
  }
  function activateTab(name) {
    state.tab = name;
    stopPolling();
    for (var i = 0; i < TABS.length; i++) {
      var t = TABS[i];
      var active = t === name;
      var btn = $("t-" + t);
      var panel = $("p-" + t);
      if (btn) {
        btn.setAttribute("aria-selected", active ? "true" : "false");
        btn.setAttribute("tabindex", active ? "0" : "-1");
        if (active) btn.classList.add("active");
        else btn.classList.remove("active");
      }
      setHidden(panel, !active);
    }
    if (name === "status") { loadStatus(); startPolling(); }
    else if (name === "devices") { loadDevices(true); loadStaticReservations(); startPolling(); }
    else if (name === "wan") { loadWan(); loadNatPanel(); }
    else if (name === "wifi") { loadWifi(); loadRelay(); }
    else if (name === "system") { loadSystem(); loadFirewallPanel(); loadParentControl(); }
  }
    function showStatusSkeletons() {
    renderStats($("dl-status"), [
      { label: "Active Devices", skeleton: true },
      { label: "Live Download", skeleton: true },
      { label: "Live Upload", skeleton: true },
      { label: "Operating Role", skeleton: true },
      { label: "Console IP", skeleton: true },
      { label: "Main Router Identity", skeleton: true }
    ]);
  }
  function loadStatus() {
    apiGet("goform/getStatus?random=" + Math.random() + "&modules=" + encodeURIComponent("internetStatus,deviceStatistics,systemInfo,wanAdvCfg,wifiRelay"), function (d) {
      var is = d.internetStatus || {};
      var ds = d.deviceStastics || d.deviceStatistics || {};
      var si = d.systemInfo || {};
      var wr = d.wifiRelay || {};
      state.wanAdv = d.wanAdvCfg || {};
      state.relayMode = wr.wifiRelayType || "disabled";
      syncModeHeaders();
      var code = is.wanConnectStatus || "";
      var stDigit = code.slice(1, 2), wanDigit = code.slice(2, 3), msgKey = code.slice(3, 7);
      var isBridge = state.relayMode === "client+ap" || state.relayMode === "ap" || wanDigit === "0";
      $("st-net").textContent = WAN_MSG[msgKey] || ("Connection State " + (code || "-"));
      $("st-dot").className = "dot " + (stDigit === "3" ? "ok" : (stDigit === "2" ? "" : "err"));
      setHidden($("st-clone-wrap"), msgKey !== "0205");
      var hostIp = isIp(location.hostname) ? location.hostname : "";
      var wanIpValid = isIp(si.statusWanIP) && si.statusWanIP !== "0.0.0.0" ? si.statusWanIP : "";
      var mgmtIp = isBridge ? (hostIp || wanIpValid || si.lanIP || "-") : (si.lanIP || hostIp || "-");
      var clientCnt = ds.statusOnlineNumber || "0";
      // Update Live Topology Map
      $("topo-up-name").textContent = wr.wifiRelaySSID ? ("Main Wi-Fi: " + wr.wifiRelaySSID) : "Upstream WAN / Main Router";
      $("topo-up-sub").textContent = isBridge ? "Layer-2 Bridge (All clients exposed)" : ("Gateway: " + (si.statusWanGaterway || "Auto") + " • WAN: " + (wanIpValid || "-"));
      $("topo-id-tag").textContent = isBridge ? "Bridged (Exposed)" : 'Shown as "router"';
      $("topo-f6-sub").textContent = mgmtIp + " • http://" + LOGIN_DOMAIN + "/";
      $("topo-lan-tag").textContent = isBridge ? "Shared Subnet" : "Private NAT";
      $("topo-dev-cnt").textContent = clientCnt + (clientCnt === "1" ? " Device" : " Devices");
      $("topo-dev-sub").textContent = isBridge ? "Wi-Fi clients only" : "All Wired + Wi-Fi hidden behind NAT";
      renderStats($("dl-status"), [
        { id: "st-clients", label: "Active Devices", value: clientCnt },
        { id: "st-down", label: "Live Download", value: fmtSpeed(ds.statusDownSpeed), cls: "down", hide: isBridge },
        { id: "st-up", label: "Live Upload", value: fmtSpeed(ds.statusUpSpeed), cls: "up", hide: isBridge },
        { id: "st-mode", label: "Operating Role", value: fmtMode(state.relayMode) },
        { id: "st-lan", label: "Console IP", value: mgmtIp },
        { id: "st-id", label: "Main Router Identity", value: isBridge ? "All Devices Exposed" : '"router" (1 Device Only)' }
      ]);
      setHidden($("st-wan-card"), isBridge);
      if (!isBridge) {
        var dnsTxt = [si.statusWanDns1, si.statusWanDns2].filter(Boolean).join(", ") || "-";
        renderStats($("dl-wan"), [
          { id: "st-type", label: "Uplink Protocol", value: (si.wanType || "-").toUpperCase() },
          { id: "st-ip", label: "Upstream WAN IP", value: si.statusWanIP || "-" },
          { id: "st-gw", label: "Main Router Gateway", value: si.statusWanGaterway || "-" },
          { id: "st-dns", label: "Upstream DNS", value: dnsTxt },
          { id: "st-mac", label: "WAN MAC", value: si.statusWanMAC || "-" },
          { id: "st-uptime", label: "Session Uptime", value: fmtTime(si.wanConnectTime) }
        ]);
      }
    });
  }
    function fmtLimitVal(v) {
    var n = parseInt(v, 10);
    return (!n || n >= 38401) ? "" : String(n);
  }
  function normLimitOut(v) {
    var s = String(v == null ? "" : v).trim();
    if (!s) return "38528";
    var n = parseInt(s, 10);
    if (isNaN(n) || n <= 0 || n >= 38401) return "38528";
    return String(n);
  }
  function buildLimitCell(initRaw, cls, labelTxt) {
    var td = safeEl("td");
    var wrap = safeEl("div", "lim-cell");
    var val = fmtLimitVal(initRaw);
    var sel = safeEl("select", cls + "-sel");
    sel.setAttribute("aria-label", labelTxt);
    var matched = false;
    for (var i = 0; i < SPEED_PRESETS.length; i++) {
      var opt = safeEl("option", null, SPEED_PRESETS[i][1]);
      opt.value = SPEED_PRESETS[i][0];
      if (opt.value === val) matched = true;
      sel.appendChild(opt);
    }
    var inp = safeEl("input", cls + "-in");
    inp.type = "number";
    inp.min = "1";
    inp.max = "38400";
    inp.placeholder = "KB/s";
    inp.setAttribute("aria-label", labelTxt + " custom KB/s");
    inp.value = val;
    if (matched) { sel.value = val; setHidden(inp, true); }
    else { sel.value = "custom"; }
    sel.onchange = function () {
      state.dirtyPanels.devices = true;
      if (sel.value === "custom") { setHidden(inp, false); inp.focus(); }
      else { inp.value = sel.value; setHidden(inp, true); }
    };
    inp.oninput = function () { state.dirtyPanels.devices = true; };
    wrap.appendChild(sel);
    wrap.appendChild(inp);
    td.appendChild(wrap);
    return td;
  }
  function renderDevicesTable() {
    var tbody = $("dev-rows");
    clearEl(tbody);
    var isBridge = state.relayMode === "client+ap" || state.relayMode === "ap";
    var query = ($("dev-search").value || "").toLowerCase().trim();
    setHidden($("dev-bridge-banner"), !isBridge);
    setHidden($("btn-switch-wisp"), !isBridge);
    $("btn-switch-wisp").textContent = state.relayMode === "ap" ? "Enable Private Router Mode" : "Enable Private WISP Mode";
    setHidden($("dev-qos-note"), isBridge);
    setHidden($("th-spd"), isBridge);
    setHidden($("th-dlim"), isBridge);
    setHidden($("th-ulim"), isBridge);
    var list = state.qosOnline.slice().filter(function (d) {
      if (!query) return true;
      var hay = ((d.qosListRemark || "") + " " + (d.qosListHostname || "") + " " + (d.qosListIP || "") + " " + (d.qosListMac || "")).toLowerCase();
      return hay.indexOf(query) !== -1;
    });
    var sk = state.qosSort.key, asc = state.qosSort.asc ? 1 : -1;
    list.sort(function (a, b) {
      var va, vb;
      if (sk === "name") {
        va = (a.qosListRemark || a.qosListHostname || "").toLowerCase();
        vb = (b.qosListRemark || b.qosListHostname || "").toLowerCase();
        return va < vb ? -asc : (va > vb ? asc : 0);
      }
      if (sk === "link") {
        va = a.qosListConnectType || ""; vb = b.qosListConnectType || "";
        return va < vb ? -asc : (va > vb ? asc : 0);
      }
      if (sk === "speed") {
        va = (parseFloat(a.qosListDownSpeed) || 0) + (parseFloat(a.qosListUpSpeed) || 0);
        vb = (parseFloat(b.qosListDownSpeed) || 0) + (parseFloat(b.qosListUpSpeed) || 0);
        return (va - vb) * asc;
      }
      va = isIp(a.qosListIP || "") ? ipToInt(a.qosListIP) : 0;
      vb = isIp(b.qosListIP || "") ? ipToInt(b.qosListIP) : 0;
      return (va - vb) * asc;
    });
    $("dev-count").textContent = String(state.qosOnline.length);
    setHidden($("dev-empty"), list.length > 0);
    setHidden($("dev-save-wrap"), isBridge || !list.length);
    for (var i = 0; i < list.length; i++) {
      (function (dev) {
        var tr = safeEl("tr");
        var mac = normMac(dev.qosListMac);
        tr.setAttribute("data-mac", mac);
        var tdName = safeEl("td");
        var nmWrap = safeEl("div", "dev-name-wrap");
        var nmIn = safeEl("input", "dev-name-in");
        nmIn.type = "text";
        nmIn.maxLength = 63;
        nmIn.value = dev.qosListRemark || dev.qosListHostname || "Unknown";
        nmIn.setAttribute("aria-label", "Rename device " + mac);
        nmIn.oninput = function () { state.dirtyPanels.devices = true; };
        nmWrap.appendChild(nmIn);
        if (dev.qosListIP === state.qosMe) {
          nmWrap.appendChild(safeEl("span", "pill me", "This Device"));
        }
        tdName.appendChild(nmWrap);
        tr.appendChild(tdName);
        var tdIp = safeEl("td");
        tdIp.appendChild(safeEl("div", null, dev.qosListIP || "-"));
        tdIp.appendChild(safeEl("div", "mono", mac || "-"));
        tr.appendChild(tdIp);
        var tdLink = safeEl("td");
        var isWifi = dev.qosListConnectType === "wifi";
        tdLink.appendChild(safeEl("span", isWifi ? "pill" : "pill wired", isWifi ? "2.4 GHz Wi-Fi" : "Ethernet LAN"));
        tr.appendChild(tdLink);
        if (!isBridge) {
          tr.appendChild(safeEl("td", null, fmtSpeed(dev.qosListDownSpeed) + " / " + fmtSpeed(dev.qosListUpSpeed)));
          tr.appendChild(buildLimitCell(dev.qosListDownLimit, "qos-down", "Down limit for " + mac));
          tr.appendChild(buildLimitCell(dev.qosListUpLimit, "qos-up", "Up limit for " + mac));
        }
        var tdAct = safeEl("td");
        var actWrap = safeEl("div", "inline");
        if (!isBridge && isIp(dev.qosListIP || "") && isMac(mac)) {
          var btnRes = safeEl("button", "btn sec sm", "Reserve IP");
          btnRes.type = "button";
          btnRes.onclick = function () { quickReserveDevice(dev.qosListIP, mac, nmIn.value); };
          actWrap.appendChild(btnRes);
        }
        if (dev.qosListIP !== state.qosMe) {
          var btnBlk = safeEl("button", "btn danger sm", "Block");
          btnBlk.type = "button";
          btnBlk.onclick = function () { submitQosList(mac, false, btnBlk); };
          actWrap.appendChild(btnBlk);
        }
        tdAct.appendChild(actWrap);
        tr.appendChild(tdAct);
        tbody.appendChild(tr);
      })(list[i]);
    }
    var bbody = $("blk-rows");
    clearEl(bbody);
    setHidden($("blk-card"), !state.qosBlocked.length);
    setHidden($("blk-empty"), state.qosBlocked.length > 0);
    for (var j = 0; j < state.qosBlocked.length; j++) {
      (function (bdev) {
        var bmac = normMac(bdev.qosListMac);
        var tr = safeEl("tr");
        tr.appendChild(safeEl("td", null, bdev.qosListRemark || bdev.qosListHostname || "Unknown"));
        tr.appendChild(safeEl("td", "mono", bmac));
        var tdA = safeEl("td");
        var btnUn = safeEl("button", "btn sec sm", "Unblock");
        btnUn.type = "button";
        btnUn.onclick = function () { submitQosList(bmac, true, btnUn); };
        tdA.appendChild(btnUn);
        tr.appendChild(tdA);
        bbody.appendChild(tr);
      })(state.qosBlocked[j]);
    }
  }
  function loadDevices(force) {
    if (state.dirtyPanels.devices && !force) return;
    apiGet("goform/getQos?random=" + Math.random() + "&modules=" + encodeURIComponent("localhost,onlineList,blackList,macFilter"), function (d) {
      if (state.dirtyPanels.devices && !force) return;
      state.qosMe = (d.localhost && d.localhost.localhost) || "";
      state.qosOnline = d.onlineList || [];
      state.qosBlocked = d.blackList || [];
      renderDevicesTable();
    });
  }
  function submitQosList(targetMac, targetAllow, btnEl) {
    var rows = $("dev-rows").querySelectorAll("tr[data-mac]");
    var editMap = {};
    var limitedCount = 0;
    for (var i = 0; i < rows.length; i++) {
      var m = rows[i].getAttribute("data-mac");
      var nmIn = rows[i].querySelector(".dev-name-in");
      var dIn = rows[i].querySelector(".qos-down-in");
      var uIn = rows[i].querySelector(".qos-up-in");
      var cleanName = nmIn ? nmIn.value.replace(/[\t\r\n]/g, "").trim() : "";
      var ent = { name: cleanName, down: null, up: null };
      if (dIn && uIn) {
        var dRaw = dIn.value.trim(), uRaw = uIn.value.trim();
        if (dRaw && (!/^\d+$/.test(dRaw) || parseInt(dRaw, 10) < 1 || parseInt(dRaw, 10) > 38400)) {
          return toast("Download limit must be 1–38400 KB/s (or Unlimited).", "err");
        }
        if (uRaw && (!/^\d+$/.test(uRaw) || parseInt(uRaw, 10) < 1 || parseInt(uRaw, 10) > 38400)) {
          return toast("Upload limit must be 1–38400 KB/s (or Unlimited).", "err");
        }
        ent.down = normLimitOut(dRaw);
        ent.up = normLimitOut(uRaw);
        if (ent.down !== "38528" || ent.up !== "38528") limitedCount++;
      }
      editMap[m] = ent;
    }
    if (limitedCount > 20) return toast("At most 20 devices can carry active speed limits.", "err");
    // Verified eCos tab order: hostname \t remark \t MAC \t upLimit \t downLimit \t access
    var lines = [];
    for (var j = 0; j < state.qosOnline.length; j++) {
      var d = state.qosOnline[j];
      var mac = normMac(d.qosListMac);
      var permit = (targetMac && mac === targetMac) ? targetAllow : true;
      var ed = editMap[mac] || {};
      var host = d.qosListHostname || "";
      var remark = (ed.name && ed.name !== host) ? ed.name : "";
      var upVal = permit ? (ed.up || normLimitOut(d.qosListUpLimit)) : "0";
      var dnVal = permit ? (ed.down || normLimitOut(d.qosListDownLimit)) : "0";
      lines.push(host + "\t" + remark + "\t" + mac + "\t" + upVal + "\t" + dnVal + "\t" + (permit ? "true" : "false"));
    }
    for (var k = 0; k < state.qosBlocked.length; k++) {
      var b = state.qosBlocked[k];
      var bmac = normMac(b.qosListMac);
      if (targetMac && bmac === targetMac && targetAllow) continue;
      lines.push((b.qosListHostname || "") + "\t" + (b.qosListRemark || "") + "\t" + bmac + "\t0\t0\tfalse");
    }
    apiPost("qos", btnEl || $("btn-save-qos"), "goform/setQos", { module1: "qosList", qosList: lines.join("\n") }, function (res) {
      handleSaveResp(res, "devices", function () { loadDevices(true); });
    });
  }
  function exportDevicesCsv() {
    var rows = ["Name,Hostname,IP,MAC,Interface,Down_KBs,Up_KBs,DownLimit_KBs,UpLimit_KBs"];
    for (var i = 0; i < state.qosOnline.length; i++) {
      var d = state.qosOnline[i];
      var cols = [
        d.qosListRemark || d.qosListHostname || "",
        d.qosListHostname || "",
        d.qosListIP || "",
        normMac(d.qosListMac),
        d.qosListConnectType || "",
        d.qosListDownSpeed || "0",
        d.qosListUpSpeed || "0",
        fmtLimitVal(d.qosListDownLimit) || "Unlimited",
        fmtLimitVal(d.qosListUpLimit) || "Unlimited"
      ];
      rows.push(cols.map(function (c) { return '"' + String(c).replace(/"/g, '""') + '"'; }).join(","));
    }
    var blob = new Blob([rows.join("\r\n")], { type: "text/csv;charset=utf-8" });
    var a = safeEl("a");
    a.href = URL.createObjectURL(blob);
    a.download = "tenda-f6-devices.csv";
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    setTimeout(function () { URL.revokeObjectURL(a.href); }, 1000);
  }
    function renderStaticTable() {
    var tbody = $("static-rows");
    clearEl(tbody);
    setHidden($("static-empty"), state.staticList.length > 0);
    for (var i = 0; i < state.staticList.length; i++) {
      (function (idx, item) {
        var tr = safeEl("tr");
        tr.appendChild(safeEl("td", "mono", item.staticIP));
        tr.appendChild(safeEl("td", "mono", normMac(item.staticMac)));
        tr.appendChild(safeEl("td", null, item.staticRemark || "-"));
        var tdA = safeEl("td");
        var del = safeEl("button", "btn danger sm", "Remove");
        del.type = "button";
        del.onclick = function () {
          state.staticList.splice(idx, 1);
          state.dirtyPanels.devices = true;
          renderStaticTable();
        };
        tdA.appendChild(del);
        tr.appendChild(tdA);
        tbody.appendChild(tr);
      })(i, state.staticList[i]);
    }
  }
  function loadStaticReservations() {
    apiGet("goform/getNAT?random=" + Math.random() + "&modules=" + encodeURIComponent("staticIPList,lanCfg"), function (d) {
      state.staticList = d.staticIPList || [];
      if (d.lanCfg) state.lanCfg = d.lanCfg;
      renderStaticTable();
    });
  }
  function quickReserveDevice(ip, mac, name) {
    $("st-res-ip").value = ip;
    $("st-res-mac").value = mac;
    $("st-res-name").value = name || "";
    addStaticEntry();
  }
  function addStaticEntry() {
    var ip = $("st-res-ip").value.trim();
    var mac = normMac($("st-res-mac").value.trim());
    var rem = $("st-res-name").value.replace(/[\t\r\n]/g, "").trim();
    var errEl = $("err-static");
    if (!isIp(ip)) { errEl.textContent = "Enter a valid IPv4 address."; return; }
    if (!isMac(mac) || mac === "00:00:00:00:00:00") { errEl.textContent = "Enter a valid unicast MAC address."; return; }
    if (state.staticList.length >= 20) { errEl.textContent = "Maximum 20 static IP reservations."; return; }
    for (var i = 0; i < state.staticList.length; i++) {
      if (state.staticList[i].staticIP === ip || normMac(state.staticList[i].staticMac) === mac) {
        errEl.textContent = "That IP or MAC is already reserved.";
        return;
      }
    }
    errEl.textContent = "";
    state.staticList.push({ staticIP: ip, staticMac: mac, staticRemark: rem });
    $("st-res-ip").value = ""; $("st-res-mac").value = ""; $("st-res-name").value = "";
    state.dirtyPanels.devices = true;
    renderStaticTable();
    toast("Added reservation — click Save Reservations to apply.", "ok");
  }
  function saveStaticReservations() {
    var lines = [];
    for (var i = 0; i < state.staticList.length; i++) {
      var r = state.staticList[i];
      lines.push(r.staticIP + "\t" + normMac(r.staticMac) + "\t" + (r.staticRemark || "") + "\t");
    }
    apiPost("static", $("btn-save-static"), "goform/setNAT", { module1: "staticIPList", staticList: lines.join("\n") }, function (res) {
      handleSaveResp(res, "devices", loadStaticReservations);
    });
  }
  function quickSwitchToWisp(triggerBtn) {
    var wiredAp = state.relayMode === "ap";
    openModal({
      title: 'Enable Private Router Mode (Appear as "router")?',
      message: wiredAp
        ? 'Access Point mode is a transparent bridge: your main router sees every client name, IP and MAC. Move the cable from the main router into the F6 WAN port, then apply. The F6 will enable private NAT and your main router will ONLY show one device named "router". Router will restart (~35s).'
        : 'Your Tenda F6 will keep its wireless link to your main router and enable private NAT (192.168.2.1 / http://' + LOGIN_DOMAIN + '/). Your main router will ONLY show one single device named "router", all phones & Ethernet PCs will be hidden behind NAT, and per-device speed limits will be active.',
      okLabel: "Enable & Reboot",
      danger: false,
      onConfirm: function () {
        if (wiredAp) {
          apiPost("relay", triggerBtn || $("btn-stealth-wisp"), "goform/setWifiRelay", {
            module1: "wifiRelay", wifiRelayType: "disabled"
          }, function (res) { handleSaveResp(res, null, null, "192.168.1.1"); });
          return;
        }
        apiGet("goform/getWifiRelay?random=" + Math.random() + "&modules=" + encodeURIComponent("wifiEn,wifiRelay"), function (d) {
          var wr = d.wifiRelay || {};
          if (!wr.wifiRelaySSID) {
            toast("Select your main router Wi-Fi first.", "err");
            activateTab("wifi");
            return;
          }
          apiPost("relay", triggerBtn || $("btn-stealth-wisp"), "goform/setWifiRelay", {
            module1: "wifiRelay",
            wifiRelayType: "wisp",
            wifiRelaySSID: wr.wifiRelaySSID,
            wifiRelayMAC: wr.wifiRelayMAC || "",
            wifiRelaySecurityMode: (wr.wifiRelaySecurityMode || "none").toLowerCase(),
            wifiRelayChannel: wr.wifiRelayChannel || "1",
            wifiRelayPwd: wr.wifiRelayPwd || ""
          }, function (res) { handleSaveResp(res, null, null, "192.168.2.1"); });
        });
      }
    });
  }
  function toggleWanFields() {
    var t = $("wan-type").value;
    setHidden($("wan-pppoe"), t !== "pppoe");
    setHidden($("wan-static"), t !== "static");
  }
  function toggleMacField() {
    setHidden($("wan-mac-manual"), $("wan-mac-mode").value !== "manual");
  }
  function loadWan() {
    apiGet("goform/getWAN?random=" + Math.random() + "&modules=" + encodeURIComponent("lanCfg,wanBasicCfg,wanAdvCfg,internetStatus"), function (d) {
      var wb = d.wanBasicCfg || {}, wa = d.wanAdvCfg || {};
      state.wanAdv = wa; state.lanCfg = d.lanCfg || {};
      $("wan-type").value = wb.wanType || "dhcp";
      $("wan-user").value = wb.wanPPPoEUser || "";
      $("wan-pass").value = wb.wanPPPoEPwd || "";
      $("wan-ip").value = wb.wanIP || "";
      $("wan-mask").value = wb.wanMask || "255.255.255.0";
      $("wan-gw").value = wb.wanGateway || "";
      $("wan-dns1").value = wb.wanDns1 || "";
      $("wan-dns2").value = wb.wanDns2 || "";
      $("wan-mac-mode").value = wa.macClone || "default";
      $("wan-mac-val").value = wa.macCurrentWan || wa.macRouter || "";
      $("wan-mac-hint").textContent = "Hardware MAC: " + (wa.macRouter || "-") + (wa.macHost ? "  •  Connected PC: " + wa.macHost : "");
      toggleWanFields(); toggleMacField();
      state.dirtyPanels.wan = false;
    });
  }
  function saveWan() {
    var t = $("wan-type").value;
    var ok = true;
    ["wan-user", "wan-ip", "wan-mask", "wan-gw", "wan-dns1", "wan-dns2", "wan-mac-val"].forEach(function (id) { setFieldErr(id, ""); });
    if (t === "pppoe" && !$("wan-user").value.trim()) ok = setFieldErr("wan-user", "Enter your ISP PPPoE username.") && ok;
    if (t === "static") {
      if (!isIp($("wan-ip").value.trim())) ok = setFieldErr("wan-ip", "Invalid IPv4 address.") && ok;
      if (!isIp($("wan-mask").value.trim())) ok = setFieldErr("wan-mask", "Invalid subnet mask.") && ok;
      if (!isIp($("wan-gw").value.trim())) ok = setFieldErr("wan-gw", "Invalid gateway IP.") && ok;
      if (!isIp($("wan-dns1").value.trim())) ok = setFieldErr("wan-dns1", "Invalid primary DNS.") && ok;
      if ($("wan-dns2").value.trim() && !isIp($("wan-dns2").value.trim())) ok = setFieldErr("wan-dns2", "Invalid secondary DNS.") && ok;
    }
    var macMode = $("wan-mac-mode").value;
    var macVal = macMode === "default" ? (state.wanAdv.macRouter || "")
      : (macMode === "clone" ? (state.wanAdv.macHost || "") : normMac($("wan-mac-val").value.trim()));
    if (macMode === "manual" && !isMac(macVal)) ok = setFieldErr("wan-mac-val", "Use format AA:BB:CC:DD:EE:FF.") && ok;
    if (!ok) return toast("Fix highlighted WAN fields first.", "err");
    var autoMtu = t === "pppoe" ? "1492" : "1500";
    apiPost("wan", $("btn-save-wan"), "goform/setWAN", {
      module1: "wanBasicCfg", module2: "wanAdvCfg",
      wanType: t,
      wanPPPoEUser: $("wan-user").value,
      wanPPPoEPwd: $("wan-pass").value,
      wanIP: $("wan-ip").value.trim(),
      wanMask: $("wan-mask").value.trim(),
      wanGateway: $("wan-gw").value.trim(),
      wanDns1: $("wan-dns1").value.trim(),
      wanDns2: $("wan-dns2").value.trim(),
      wanServerName: state.wanAdv.wanServerName || "",
      wanServiceName: state.wanAdv.wanServiceName || ""
    }, function (r1) {
      if (String(r1.errCode) !== "0") return handleSaveResp(r1, "wan");
      apiPost("wan2", $("btn-save-wan"), "goform/setSysTools", {
        module1: "wanAdvCfg",
        wanServerName: state.wanAdv.wanServerName || "",
        wanServiceName: state.wanAdv.wanServiceName || "",
        wanMTU: autoMtu,
        macClone: macMode,
        wanMAC: macVal,
        wanSpeed: state.wanAdv.wanSpeed || "auto"
      }, function (r2) { handleSaveResp(r2, "wan", loadWan); });
    });
  }
  function renderPortList() {
    var tbody = $("pf-rows");
    clearEl(tbody);
    setHidden($("pf-empty"), state.portList.length > 0);
    for (var i = 0; i < state.portList.length; i++) {
      (function (idx, r) {
        var tr = safeEl("tr");
        tr.appendChild(safeEl("td", null, r.name || ("Rule " + (idx + 1))));
        tr.appendChild(safeEl("td", "mono", r.portListExtranetPort));
        tr.appendChild(safeEl("td", "mono", r.portListIntranetIP));
        tr.appendChild(safeEl("td", "mono", r.portListIntranetPort));
        tr.appendChild(safeEl("td", null, String(r.portListProtocol || "both").toUpperCase()));
        var tdA = safeEl("td");
        var del = safeEl("button", "btn danger sm", "Remove");
        del.type = "button";
        del.onclick = function () {
          state.portList.splice(idx, 1);
          state.dirtyPanels.wan = true;
          renderPortList();
        };
        tdA.appendChild(del);
        tr.appendChild(tdA);
        tbody.appendChild(tr);
      })(i, state.portList[i]);
    }
  }
  function loadNatPanel() {
    apiGet("goform/getNAT?random=" + Math.random() + "&modules=" + encodeURIComponent("portList,dmz,upnp,ddns"), function (d) {
      state.portList = d.portList || [];
      renderPortList();
      var dmz = d.dmz || {}, upnp = d.upnp || {}, ddns = d.ddns || {};
      $("dmz-en").checked = dmz.dmzEn === "true";
      $("dmz-ip").value = dmz.dmzHostIP || "";
      setHidden($("dmz-ip-row"), !$("dmz-en").checked);
      $("upnp-en").checked = upnp.upnpEn !== "false";
      $("ddns-en").checked = ddns.ddnsEn === "true";
      if (ddns.ddnsServer) $("ddns-srv").value = ddns.ddnsServer;
      $("ddns-host").value = ddns.ddnsDomain || "";
      $("ddns-user").value = ddns.ddnsUser || "";
      $("ddns-pass").value = ddns.ddnsPwd || "";
      $("ddns-status").textContent = ddns.ddnsStatus || ($("ddns-en").checked ? "Enabled" : "Off");
      setHidden($("ddns-fields"), !$("ddns-en").checked);
      state.dirtyPanels.wan = false;
    });
  }
  function addPortRule() {
    var err = $("err-pf");
    var name = $("pf-name").value.trim();
    var extP = parseInt($("pf-ext").value, 10);
    var ip = $("pf-ip").value.trim();
    var intP = parseInt($("pf-int").value, 10);
    var proto = $("pf-proto").value;
    if (!isIp(ip)) { err.textContent = "Enter a valid LAN Internal IP."; return; }
    if (isNaN(extP) || extP < 1 || extP > 65535 || isNaN(intP) || intP < 1 || intP > 65535) {
      err.textContent = "Ports must be between 1 and 65535."; return;
    }
    if (state.portList.length >= 16) { err.textContent = "Maximum 16 port forwarding rules."; return; }
    err.textContent = "";
    state.portList.push({
      name: name,
      portListIntranetIP: ip,
      portListIntranetPort: String(intP),
      portListExtranetPort: String(extP),
      portListProtocol: proto
    });
    $("pf-name").value = ""; $("pf-ext").value = ""; $("pf-ip").value = ""; $("pf-int").value = "";
    state.dirtyPanels.wan = true;
    renderPortList();
  }
  function savePortForwarding() {
    var parts = [];
    for (var i = 0; i < state.portList.length; i++) {
      var r = state.portList[i];
      parts.push(r.portListIntranetIP + ";" + r.portListIntranetPort + ";" + r.portListExtranetPort + ";" + (r.portListProtocol || "both"));
    }
    apiPost("portfwd", $("btn-save-pf"), "goform/setNAT", { module1: "portList", portList: parts.join("~") }, function (res) {
      handleSaveResp(res, "wan", loadNatPanel);
    });
  }
  function saveDmzUpnp() {
    var dmzOn = $("dmz-en").checked;
    var dmzIp = $("dmz-ip").value.trim();
    if (!setFieldErr("dmz-ip", dmzOn && !isIp(dmzIp) ? "Enter a valid LAN IP for DMZ host." : "")) return;
    apiPost("nat", $("btn-save-nat"), "goform/setNAT", {
      module1: "dmz", dmzEn: dmzOn ? "true" : "false", dmzHostIP: dmzIp,
      module2: "upnp", upnpEn: $("upnp-en").checked ? "true" : "false"
    }, function (res) { handleSaveResp(res, "wan", loadNatPanel); });
  }
  function saveDdns() {
    apiPost("ddns", $("btn-save-ddns"), "goform/setNAT", {
      module1: "ddns",
      ddnsEn: $("ddns-en").checked ? "true" : "false",
      ddnsServer: $("ddns-srv").value,
      ddnsDomain: $("ddns-host").value.trim(),
      ddnsUser: $("ddns-user").value.trim(),
      ddnsPwd: $("ddns-pass").value
    }, function (res) { handleSaveResp(res, "wan", loadNatPanel); });
  }
    function syncWifiPasswordRules() {
    var open = $("wf-sec").value === "none";
    setHidden($("wf-pwd-row"), open);
    if (open) $("wf-pwd").removeAttribute("minlength");
    else $("wf-pwd").setAttribute("minlength", "8");
  }
  function loadWifi() {
    apiGet("goform/getWifi?random=" + Math.random() + "&modules=" + encodeURIComponent("wifiEn,wifiBasicCfg,wifiAdvCfg,wifiPower,wifiTime,wifiWPS,wifiVirSsid"), function (d) {
      var we = d.wifiEn || {}, wb = d.wifiBasicCfg || {}, wa = d.wifiAdvCfg || {};
      var wp = d.wifiPower || {}, wt = d.wifiTime || {}, wps = d.wifiWPS || {}, wv = d.wifiVirSsid || {};
      $("wf-en").checked = we.wifiEn === "true";
      $("wf-ssid").value = wb.wifiSSID || "";
      var secMode = (wb.wifiSecurityMode || "wpa2-psk").toLowerCase();
      if (secMode === "wpa/wpa2-psk") secMode = "wpa&wpa2";
      $("wf-sec").value = secMode;
      $("wf-pwd").value = wb.wifiPwd || "";
      $("wf-hide").checked = wb.wifiHideSSID === "true";
      if (wa.wifiMode) $("wf-mode").value = wa.wifiMode;
      var chSel = $("wf-ch");
      var maxCh = parseInt(wa.wifiMaxChannel, 10) || 11;
      for (var i = 0; i < chSel.options.length; i++) {
        var cv = parseInt(chSel.options[i].value, 10);
        if (!isNaN(cv)) chSel.options[i].disabled = cv > maxCh;
      }
      chSel.disabled = false;
      chSel.value = wa.wifiChannel || "auto";
      var rawBw = String(wa.wifiBandwidth || "Auto");
      $("wf-bw").value = rawBw.toLowerCase() === "auto" ? "Auto" : rawBw;
      var pwrUi = wp.wifiPower === "normal" ? "medium" : (wp.wifiPower || "high");
      $("wf-pwr").value = pwrUi;
      var lockedCh = state.relayMode === "client+ap" || state.relayMode === "wisp";
      setHidden($("wf-ch-row"), lockedCh);
      setHidden($("wf-bw-row"), lockedCh);
      setHidden($("wf-relay-hint"), !lockedCh);
      $("wf-cur").textContent = "Ch " + (wa.wifiChannelCurrent || "-") + " • " + (wa.wifiBandwidthCurrent || "-") + " MHz";
      $("wps-en").checked = wps.wpsEn === "true";
      $("wps-pin").textContent = wps.wpsPIN ? ("PIN: " + wps.wpsPIN) : "";
      $("wsch-en").checked = wt.wifiTimeEn === "true";
      setHidden($("wsch-fields"), !$("wsch-en").checked);
      if (wt.wifiTimeClose && wt.wifiTimeClose.indexOf("-") !== -1) {
        var tp = wt.wifiTimeClose.split("-");
        $("wsch-start").value = tp[0] || "00:00";
        $("wsch-end").value = tp[1] || "07:00";
      }
      if (wt.wifiTimeDate && wt.wifiTimeDate.length >= 8) {
        var dayChecks = $("wsch-days").querySelectorAll("input[data-wday]");
        for (var k = 0; k < dayChecks.length; k++) {
          var idx = parseInt(dayChecks[k].getAttribute("data-wday"), 10);
          dayChecks[k].checked = wt.wifiTimeDate.charAt(idx) === "1";
        }
      }
      $("gv-en").checked = String(wv.multiWifiEnable) === "1";
      $("gv-ssid").value = wv.multiWifiSSID || "";
      $("gv-pwd").value = wv.multiWifiPwd || "";
      setHidden($("gv-fields"), !$("gv-en").checked);
      syncWifiPasswordRules();
      state.dirtyPanels.wifi = false;
    });
    apiGet("goform/getNAT?random=" + Math.random() + "&modules=apIsolation", function (d) {
      if (d && d.apIsolation) $("wf-iso").checked = d.apIsolation.apIsolationEn === "true";
    });
  }
  function getWifiScheduleBits() {
    var checks = $("wsch-days").querySelectorAll("input[data-wday]");
    var bits = ["0", "0", "0", "0", "0", "0", "0", "0"];
    var all = true;
    for (var i = 0; i < checks.length; i++) {
      var idx = parseInt(checks[i].getAttribute("data-wday"), 10);
      bits[idx] = checks[i].checked ? "1" : "0";
      if (!checks[i].checked) all = false;
    }
    bits[0] = all ? "1" : "0";
    return bits.join("");
  }
  function saveWifi() {
    var ssid = $("wf-ssid").value, sec = $("wf-sec").value, pwd = $("wf-pwd").value;
    var ok = true;
    ok = setFieldErr("wf-ssid", !isSsid(ssid) ? "SSID must be 1–32 printable characters." : "") && ok;
    ok = setFieldErr("wf-pwd", sec !== "none" && !isWpa(pwd) ? "Password must be 8–63 ASCII chars (or 64 hex)." : "") && ok;
    var gvEn = $("gv-en").checked ? "1" : "0";
    var gvSsid = $("gv-ssid").value, gvPwd = $("gv-pwd").value;
    if (gvEn === "1") {
      ok = setFieldErr("gv-ssid", !isSsid(gvSsid) ? "Guest SSID must be 1–32 characters." : "") && ok;
      ok = setFieldErr("gv-pwd", gvPwd && !isWpa(gvPwd) ? "Leave blank for open or enter 8–63 ASCII chars." : "") && ok;
    } else {
      setFieldErr("gv-ssid", ""); setFieldErr("gv-pwd", "");
    }
    if (!ok) return toast("Fix highlighted Wi-Fi fields first.", "err");
    var wschOn = $("wsch-en").checked;
    var tStart = $("wsch-start").value.trim(), tEnd = $("wsch-end").value.trim();
    if (wschOn && (!isTimeHHMM(tStart) || !isTimeHHMM(tEnd))) {
      return toast("Wi-Fi schedule times must use HH:MM (00:00–23:59).", "err");
    }
    var eCosPwr = $("wf-pwr").value === "medium" ? "normal" : $("wf-pwr").value;
    apiPost("wifi", $("btn-save-wifi"), "goform/setWifi", {
      module1: "wifiEn", wifiEn: $("wf-en").checked ? "true" : "false",
      module2: "wifiBasicCfg", wifiSSID: ssid, wifiSecurityMode: sec, wifiPwd: pwd, wifiHideSSID: $("wf-hide").checked ? "true" : "false",
      module3: "wifiTime", wifiTimeEn: wschOn ? "true" : "false", wifiTimeClose: tStart + "-" + tEnd, wifiTimeDate: getWifiScheduleBits(),
      module4: "wifiWPS", wpsEn: $("wps-en").checked ? "true" : "false",
      module5: "wifiAdvCfg", wifiMode: $("wf-mode").value, wifiChannel: $("wf-ch").value, wifiBandwidth: $("wf-bw").value,
      module6: "wifiPower", wifiPower: eCosPwr,
      module7: "wifiVirSsid", multiWifiEnable: gvEn, multiWifiSSID: gvSsid, multiWifiPwd: gvPwd
    }, function (res) {
      if (String(res.errCode) !== "0") return handleSaveResp(res, "wifi");
      apiPost("wfiso", $("btn-save-wifi"), "goform/setNAT", {
        module1: "apIsolation", apIsolationEn: $("wf-iso").checked ? "true" : "false"
      }, function (r2) { handleSaveResp(r2, "wifi", loadWifi); });
    });
  }
  function loadRelay() {
    apiGet("goform/getWifiRelay?random=" + Math.random() + "&modules=" + encodeURIComponent("wifiEn,wifiRelay"), function (d) {
      var wr = d.wifiRelay || {};
      state.relayMode = wr.wifiRelayType || "disabled";
      syncModeHeaders();
      $("rl-mode").value = state.relayMode;
      $("rl-ssid").value = wr.wifiRelaySSID || "";
      $("rl-pwd").value = wr.wifiRelayPwd || "";
      var stMap = { bridgeSuccess: "Linked", disconnect: "Not Linked", pwdError: "Password Error" };
      $("rl-status").textContent = stMap[wr.wifiRelayConnectStatus] || (wr.wifiRelayConnectStatus || "-");
      state.scanSelected = {
        wifiRelaySSID: wr.wifiRelaySSID || "",
        wifiRelayMAC: wr.wifiRelayMAC || "",
        wifiRelaySecurityMode: wr.wifiRelaySecurityMode || "none",
        wifiRelayChannel: wr.wifiRelayChannel || "1"
      };
      setHidden($("rl-up"), state.relayMode === "disabled" || state.relayMode === "ap");
    });
  }
  function makeSignalBars(dbm) {
    var n = parseInt(dbm, 10) || -95;
    if (n > 0) n = -n;
    var bars = n > -60 ? 4 : (n > -70 ? 3 : (n > -80 ? 2 : 1));
    var wrap = safeEl("span", "sig " + (bars >= 3 ? "" : (bars === 2 ? "mid" : "low")));
    wrap.setAttribute("aria-hidden", "true");
    for (var i = 0; i < 4; i++) {
      wrap.appendChild(safeEl("i", "b" + (i + 1) + (i < bars ? " on" : "")));
    }
    return wrap;
  }
  function scanUpstream() {
    var btn = $("rl-scan-btn");
    setBusy(btn, true);
    apiGet("goform/getWifiRelay?random=" + Math.random() + "&modules=wifiScan", function (d) {
      setBusy(btn, false);
      var list = (d.wifiScan || []).slice().sort(function (a, b) {
        var sa = parseInt(a.wifiScanSignalStrength, 10) || -99; if (sa > 0) sa = -sa;
        var sb = parseInt(b.wifiScanSignalStrength, 10) || -99; if (sb > 0) sb = -sb;
        return sb - sa;
      });
      var tbody = $("rl-scan-rows");
      clearEl(tbody);
      setHidden($("rl-scan-tbl"), false);
      setHidden($("rl-scan-empty"), list.length > 0);
      for (var i = 0; i < list.length; i++) {
        (function (ap) {
          var tr = safeEl("tr");
          var td0 = safeEl("td");
          var pick = safeEl("button", "btn sec sm", "Select");
          pick.type = "button";
          pick.onclick = function () {
            $("rl-ssid").value = ap.wifiScanSSID || "";
            state.scanSelected = {
              wifiRelaySSID: ap.wifiScanSSID || "",
              wifiRelayMAC: ap.wifiScanMAC || "",
              wifiRelaySecurityMode: (ap.wifiScanSecurityMode || "none").toLowerCase(),
              wifiRelayChannel: ap.wifiScanChannel || "1"
            };
            state.dirtyPanels.wifi = true;
            toast("Selected " + (ap.wifiScanSSID || "(hidden)"), "ok");
          };
          td0.appendChild(pick); tr.appendChild(td0);
          tr.appendChild(safeEl("td", null, ap.wifiScanSSID || "(hidden)"));
          tr.appendChild(safeEl("td", null, ap.wifiScanChannel || "-"));
          tr.appendChild(safeEl("td", null, ap.wifiScanSecurityMode || "none"));
          var tdSig = safeEl("td");
          tdSig.appendChild(makeSignalBars(ap.wifiScanSignalStrength));
          var dbm = parseInt(ap.wifiScanSignalStrength, 10) || -95;
          if (dbm > 0) dbm = -dbm;
          tdSig.appendChild(document.createTextNode(dbm + " dBm"));
          tr.appendChild(tdSig);
          tbody.appendChild(tr);
        })(list[i]);
      }
    }, function () {
      setBusy(btn, false);
      toast("Wi-Fi scan timed out.", "err");
    });
  }
  function saveRelay() {
    var m = $("rl-mode").value;
    var sub = {
      module1: "wifiRelay",
      wifiRelayType: m,
      wifiRelaySSID: (state.scanSelected && state.scanSelected.wifiRelaySSID) || "",
      wifiRelayMAC: (state.scanSelected && state.scanSelected.wifiRelayMAC) || "",
      wifiRelaySecurityMode: (state.scanSelected && state.scanSelected.wifiRelaySecurityMode) || "none",
      wifiRelayChannel: (state.scanSelected && state.scanSelected.wifiRelayChannel) || "1"
    };
    setFieldErr("rl-ssid", ""); setFieldErr("rl-pwd", "");
    if (m === "wisp" || m === "client+ap") {
      if (!$("rl-ssid").value.trim()) return setFieldErr("rl-ssid", "Select or enter your main router Wi-Fi SSID.");
      sub.wifiRelaySSID = $("rl-ssid").value.trim();
      sub.wifiRelayPwd = $("rl-pwd").value;
      if (sub.wifiRelaySecurityMode !== "none" && !isWpa(sub.wifiRelayPwd)) {
        return setFieldErr("rl-pwd", "Main router Wi-Fi password must be 8–63 ASCII chars.");
      }
    }
    var targetAfter = m === "wisp" ? "192.168.2.1" : LOGIN_DOMAIN;
    openModal({
      title: "Apply Operating Role & Reboot?",
      message: "Switching to " + fmtMode(m) + " will restart the router (~35s)." + (m === "wisp" ? ' Your main router will now see only one device named "router".' : ""),
      okLabel: "Apply & Reboot",
      danger: false,
      onConfirm: function () {
        apiPost("relay", $("btn-save-relay"), "goform/setWifiRelay", sub, function (res) {
          handleSaveResp(res, "wifi", null, targetAfter);
        });
      }
    });
  }
    function loadSystem() {
    apiGet("goform/getSysTools?random=" + Math.random() + "&modules=" + encodeURIComponent("loginAuth,lanCfg,softWare,wifiRelay,sysTime"), function (d) {
      var la = d.loginAuth || {}, lc = d.lanCfg || {}, sw = d.softWare || {}, wr = d.wifiRelay || {}, st = d.sysTime || {};
      state.hasPwd = la.hasLoginPwd === "true";
      state.lanCfg = lc;
      setHidden($("sys-old-row"), !state.hasPwd);
      setHidden($("btn-logout"), !state.hasPwd);
      setHidden($("btn-logout-mob"), !state.hasPwd);
      setHidden($("sys-nopwd-warn"), state.hasPwd);
      setHidden($("nopwd-bar"), state.hasPwd);
      setHidden($("f-lan"), wr.wifiRelayType === "ap" || wr.wifiRelayType === "client+ap");
      var lanLoaded = !!(lc.lanIP && lc.lanMask);
      state.lanLoaded = lanLoaded;
      $("btn-save-lan").disabled = !lanLoaded;
      if (!lanLoaded) toast("Could not load current LAN settings from router. LAN save disabled to avoid overwriting them.", "err");
      $("lan-ip").value = lc.lanIP || "";
      $("lan-mask").value = lc.lanMask || "";
      $("lan-dhcp").checked = lc.dhcpEn === "true";
      $("lan-start").value = lc.lanDhcpStartIP || "";
      $("lan-end").value = lc.lanDhcpEndIP || "";
      $("lan-dns1").value = lc.lanDns1 || "";
      $("lan-dns2").value = lc.lanDns2 || "";
      $("sys-ver").textContent = sw.softVersion || "-";
      $("sched-reboot").checked = sw.autoMaintenanceEn === "true";
      if (st.sysTimeZone != null) $("tz-sel").value = String(st.sysTimeZone);
      $("sys-clock").textContent = st.sysTimecurrentTime || "--:--";
      state.dirtyPanels.system = false;
    });
  }
  function saveLan() {
    var ip = $("lan-ip").value.trim(), mask = $("lan-mask").value.trim();
    var s = $("lan-start").value.trim(), e = $("lan-end").value.trim();
    var d1 = $("lan-dns1").value.trim(), d2 = $("lan-dns2").value.trim();
    var dhcpOn = $("lan-dhcp").checked;
    var ok = true;
    ["lan-ip", "lan-mask", "lan-start", "lan-end", "lan-dns1", "lan-dns2"].forEach(function (id) { setFieldErr(id, ""); });
    if (!isIp(ip)) ok = setFieldErr("lan-ip", "Invalid LAN IPv4 address.") && ok;
    if (mask !== "255.255.255.0" && mask !== "255.255.0.0" && mask !== "255.0.0.0") {
      ok = setFieldErr("lan-mask", "Mask must be 255.255.255.0, 255.255.0.0, or 255.0.0.0.") && ok;
    } else if (ok && !isHostInSubnet(ip, mask)) {
      ok = setFieldErr("lan-ip", "LAN IP cannot be a network or broadcast address.") && ok;
    }
    if (dhcpOn && ok) {
      if (!isIp(s) || !isSameSubnet(s, ip, mask) || !isHostInSubnet(s, mask)) {
        ok = setFieldErr("lan-start", "Start IP must be inside the LAN subnet.") && ok;
      }
      if (!isIp(e) || !isSameSubnet(e, ip, mask) || !isHostInSubnet(e, mask)) {
        ok = setFieldErr("lan-end", "End IP must be inside the LAN subnet.") && ok;
      }
      if (ok && ipToInt(s) >= ipToInt(e)) {
        ok = setFieldErr("lan-end", "Pool End IP must be greater than Start IP.") && ok;
      }
    }
    if (d1 && !isIp(d1)) ok = setFieldErr("lan-dns1", "Invalid Primary DNS.") && ok;
    if (d2 && !isIp(d2)) ok = setFieldErr("lan-dns2", "Invalid Secondary DNS.") && ok;
    if (!ok) return toast("Fix highlighted LAN / DHCP errors first.", "err");
    if (!state.lanLoaded) return toast("LAN settings were not loaded from the router, so saving is disabled.", "err");
    var payload = {
      module1: "lanCfg", lanIP: ip, lanMask: mask,
      dhcpEn: dhcpOn ? "true" : "false",
      lanDns1: d1 || ip, lanDns2: d2
    };
    if (dhcpOn) { payload.lanDhcpStartIP = s; payload.lanDhcpEndIP = e; }
    // lanCfg is read via getSysTools; stock builds differ on the setter, so try
    // setSysTools first and fall back to setNAT only on an empty/unconfirmed reply.
    apiPost("lan", $("btn-save-lan"), "goform/setSysTools", payload, function (res) {
      var code = String(res && res.errCode != null ? res.errCode : "");
      if (code === "" && !res.httpStatus) {
        apiPost("lan", $("btn-save-lan"), "goform/setNAT", payload, function (res2) {
          handleSaveResp(res2, "system", loadSystem, ip);
        });
      } else {
        handleSaveResp(res, "system", loadSystem, ip);
      }
    });
  }
  function renderMacFilterTable() {
    var mode = $("mac-mode").value;
    var tbody = $("mac-rows");
    clearEl(tbody);
    setHidden($("mf-import-wrap"), mode !== "pass");
    // In Whitelist ("pass") mode, guarantee local console MAC is always present so user cannot lock themselves out
    if (mode === "pass" && state.localHostMac) {
      var hasLocal = false;
      for (var c = 0; c < state.macFilterList.length; c++) {
        if (state.macFilterList[c].filterMode === "pass" && normMac(state.macFilterList[c].mac) === state.localHostMac) {
          hasLocal = true;
          break;
        }
      }
      if (!hasLocal) {
        state.macFilterList.unshift({ filterMode: "pass", mac: state.localHostMac, hostname: "", remark: "This Console Device" });
      }
    }
    var shown = 0;
    for (var i = 0; i < state.macFilterList.length; i++) {
      if (state.macFilterList[i].filterMode !== mode) continue;
      shown++;
      (function (idx, item) {
        var m = normMac(item.mac);
        var tr = safeEl("tr");
        tr.appendChild(safeEl("td", "mono", m));
        tr.appendChild(safeEl("td", null, item.remark || item.hostname || "-"));
        var tdA = safeEl("td");
        if (mode === "pass" && m === state.localHostMac) {
          tdA.appendChild(safeEl("span", "pill me", "Protected (This PC)"));
        } else {
          var del = safeEl("button", "btn danger sm", "Remove");
          del.type = "button";
          del.onclick = function () {
            state.macFilterList.splice(idx, 1);
            state.dirtyPanels.system = true;
            renderMacFilterTable();
          };
          tdA.appendChild(del);
        }
        tr.appendChild(tdA);
        tbody.appendChild(tr);
      })(i, state.macFilterList[i]);
    }
    setHidden($("mac-empty"), shown > 0);
  }
  function addMacFilterEntry() {
    var mac = normMac($("mf-mac").value.trim());
    var rem = $("mf-rem").value.replace(/[\t\r\n]/g, "").trim();
    var mode = $("mac-mode").value;
    var err = $("err-mf");
    if (!isMac(mac) || mac === "00:00:00:00:00:00") { err.textContent = "Enter a valid unicast MAC (AA:BB:CC:DD:EE:FF)."; return; }
    if (mode === "deny" && mac === state.localHostMac) { err.textContent = "Cannot blacklist your own connected console device."; return; }
    var countMode = 0;
    for (var i = 0; i < state.macFilterList.length; i++) {
      if (state.macFilterList[i].filterMode === mode) {
        countMode++;
        if (normMac(state.macFilterList[i].mac) === mac) { err.textContent = "That MAC address is already listed."; return; }
      }
    }
    if (countMode >= 32) { err.textContent = "Maximum 32 MAC entries allowed."; return; }
    err.textContent = "";
    state.macFilterList.push({ filterMode: mode, mac: mac, hostname: "", remark: rem });
    $("mf-mac").value = ""; $("mf-rem").value = "";
    state.dirtyPanels.system = true;
    renderMacFilterTable();
  }
  function importOnlineToWhitelist() {
    for (var i = 0; i < state.macOnlineList.length; i++) {
      var o = state.macOnlineList[i];
      var m = normMac(o.qosListMac || o.mac || "");
      if (!isMac(m)) continue;
      var exists = false;
      for (var j = 0; j < state.macFilterList.length; j++) {
        if (state.macFilterList[j].filterMode === "pass" && normMac(state.macFilterList[j].mac) === m) { exists = true; break; }
      }
      if (!exists) {
        state.macFilterList.push({ filterMode: "pass", mac: m, hostname: o.qosListHostname || "", remark: o.qosListRemark || o.qosListHostname || "" });
      }
    }
    state.dirtyPanels.system = true;
    renderMacFilterTable();
    toast("Imported online devices into Whitelist — click Save to apply.", "ok");
  }
  function loadFirewallPanel() {
    apiGet("goform/getNAT?random=" + Math.random() + "&modules=" + encodeURIComponent("ping,macFilter,localhost,onlineList"), function (d) {
      if (d.ping) $("fw-ping").checked = d.ping.pingEn !== "false";
      state.localHostMac = d.localhost && d.localhost.localhostMAC ? normMac(d.localhost.localhostMAC) : "";
      state.macOnlineList = d.onlineList || [];
      if (d.macFilter) {
        $("mac-mode").value = d.macFilter.curFilterMode || "deny";
        state.macFilterList = d.macFilter.macFilterList || [];
      }
      renderMacFilterTable();
    });
  }
  function saveFirewallPanel() {
    var mode = $("mac-mode").value;
    var lines = [];
    for (var i = 0; i < state.macFilterList.length; i++) {
      var m = state.macFilterList[i];
      if (m.filterMode === mode) {
        lines.push((m.hostname || "") + "\t" + (m.remark || "") + "\t" + normMac(m.mac));
      }
    }
    apiPost("fw", $("btn-save-fw"), "goform/setNAT", {
      module1: "ping", pingEn: $("fw-ping").checked ? "true" : "false",
      module2: "macFilter", filterMode: mode, macFilterList: lines.join("\n")
    }, function (res) { handleSaveResp(res, "system", loadFirewallPanel); });
  }
  function renderDomainFilterTable() {
    var mode = $("pc-url-mode").value;
    setHidden($("pc-url-wrap"), mode === "disable");
    var tbody = $("url-rows");
    clearEl(tbody);
    setHidden($("url-empty"), state.parentUrls.length > 0);
    for (var i = 0; i < state.parentUrls.length; i++) {
      (function (idx, dom) {
        var tr = safeEl("tr");
        tr.appendChild(safeEl("td", "mono", String(idx + 1)));
        tr.appendChild(safeEl("td", null, dom));
        var tdA = safeEl("td");
        var del = safeEl("button", "btn danger sm", "Remove");
        del.type = "button";
        del.onclick = function () {
          state.parentUrls.splice(idx, 1);
          state.dirtyPanels.system = true;
          renderDomainFilterTable();
        };
        tdA.appendChild(del);
        tr.appendChild(tdA);
        tbody.appendChild(tr);
      })(i, state.parentUrls[i]);
    }
  }
  function addDomainEntry() {
    var raw = $("pc-url-in").value.trim().toLowerCase();
    var err = $("err-pc-url");
    if (!raw || !/^([a-z]+:\/\/)?[a-z0-9\-_]{2,}(\.[a-z0-9\-_%&?\/.=]+)*$/i.test(raw)) {
      err.textContent = "Enter a valid domain keyword (e.g. facebook.com or youtube).";
      return;
    }
    if (state.parentUrls.indexOf(raw) !== -1) { err.textContent = "That domain keyword is already listed."; return; }
    if (state.parentUrls.length >= 32) { err.textContent = "Maximum 32 domain keywords."; return; }
    err.textContent = "";
    state.parentUrls.push(raw);
    $("pc-url-in").value = "";
    state.dirtyPanels.system = true;
    renderDomainFilterTable();
  }
  function getParentScheduleBits() {
    var checks = $("pc-days").querySelectorAll("input[data-pday]");
    var bits = ["0", "0", "0", "0", "0", "0", "0", "0"];
    var all = true;
    for (var i = 0; i < checks.length; i++) {
      var idx = parseInt(checks[i].getAttribute("data-pday"), 10);
      bits[idx] = checks[i].checked ? "1" : "0";
      if (!checks[i].checked) all = false;
    }
    bits[0] = all ? "1" : "0";
    return bits.join("");
  }
  function loadParentControl() {
    apiGet("goform/getParentControl?random=" + Math.random() + "&modules=" + encodeURIComponent("parentCtrlList,parentAccessCtrl"), function (d) {
      state.parentList = d.parentCtrlList || [];
      var pa = d.parentAccessCtrl || {};
      if (pa.parentCtrlOnlineTime && pa.parentCtrlOnlineTime.indexOf("-") !== -1) {
        var tp = pa.parentCtrlOnlineTime.split("-");
        $("pc-start").value = tp[0] || "18:00";
        $("pc-end").value = tp[1] || "22:00";
      }
      if (pa.parentCtrlOnlineDate && pa.parentCtrlOnlineDate.length >= 8) {
        state.parentDate = pa.parentCtrlOnlineDate;
        var dChecks = $("pc-days").querySelectorAll("input[data-pday]");
        for (var k = 0; k < dChecks.length; k++) {
          var di = parseInt(dChecks[k].getAttribute("data-pday"), 10);
          dChecks[k].checked = pa.parentCtrlOnlineDate.charAt(di) === "1";
        }
      }
      if (pa.parentCtrlURLFilterMode) $("pc-url-mode").value = pa.parentCtrlURLFilterMode;
      state.parentUrls = Array.isArray(pa.parentCtrlURL) ? pa.parentCtrlURL.slice() : [];
      renderDomainFilterTable();
      var tbody = $("pc-rows");
      clearEl(tbody);
      setHidden($("pc-empty"), state.parentList.length > 0);
      for (var i = 0; i < state.parentList.length; i++) {
        (function (idx, item) {
          var tr = safeEl("tr");
          tr.appendChild(safeEl("td", null, item.parentCtrlRemark || item.parentCtrlHostname || "Unknown"));
          tr.appendChild(safeEl("td", "mono", item.parentCtrlIP || "-"));
          tr.appendChild(safeEl("td", "mono", normMac(item.parentCtrlMAC)));
          var tdC = safeEl("td");
          var chk = safeEl("input");
          chk.type = "checkbox";
          chk.checked = item.parentCtrlEn === "true";
          chk.setAttribute("aria-label", "Restrict " + (item.parentCtrlHostname || item.parentCtrlMAC));
          chk.onchange = function () { state.parentList[idx].parentCtrlEn = chk.checked ? "true" : "false"; state.dirtyPanels.system = true; };
          tdC.appendChild(chk);
          tr.appendChild(tdC);
          tbody.appendChild(tr);
        })(i, state.parentList[i]);
      }
    });
  }
  function saveParentControl() {
    var st = $("pc-start").value.trim(), en = $("pc-end").value.trim();
    if (!isTimeHHMM(st) || !isTimeHHMM(en)) return toast("Schedule times must use HH:MM.", "err");
    var dateBits = getParentScheduleBits();
    if (dateBits === "00000000") return toast("Select at least one allowed day.", "err");
    if ($("pc-url-in").value.trim()) addDomainEntry();
    var lines = [];
    for (var i = 0; i < state.parentList.length; i++) {
      var p = state.parentList[i];
      lines.push((p.parentCtrlHostname || "") + "\t" + (p.parentCtrlRemark || "") + "\t" + normMac(p.parentCtrlMAC) + "\t" + (p.parentCtrlIP || "") + "\t" + (p.parentCtrlEn === "true" ? "true" : "false"));
    }
    apiPost("parent", $("btn-save-parent"), "goform/setParentControl", {
      module1: "parentCtrlList", onlineList: lines.join("\n"),
      module2: "parentAccessCtrl",
      parentCtrlOnlineTime: st + "-" + en,
      parentCtrlOnlineDate: dateBits,
      parentCtrlURLFilterMode: $("pc-url-mode").value,
      urlList: state.parentUrls.join("\n")
    }, function (res) { handleSaveResp(res, "system", loadParentControl); });
  }
  function saveTimeSchedule() {
    apiPost("time", $("btn-save-time"), "goform/setSysTools", {
      module1: "sysTime", sysTimeZone: $("tz-sel").value,
      module2: "softWare", autoMaintenanceEn: $("sched-reboot").checked ? "true" : "false"
    }, function (res) { handleSaveResp(res, "system", loadSystem); });
  }
  function validatePasswordMatch() {
    var nw = $("sys-new-pwd").value;
    var cf = $("sys-cfm-pwd").value;
    var ok1 = setFieldErr("sys-new-pwd", nw && (nw.length < 4 || nw.length > 32) ? "Password must be 4–32 characters." : "");
    var ok2 = setFieldErr("sys-cfm-pwd", cf && nw !== cf ? "Passwords do not match." : "");
    return ok1 && ok2;
  }
  function savePassword() {
    var nw = $("sys-new-pwd").value, cf = $("sys-cfm-pwd").value;
    var ok = true;
    setFieldErr("sys-old-pwd", "");
    if (nw.length < 4 || nw.length > 32) ok = setFieldErr("sys-new-pwd", "New password must be 4–32 characters.") && ok;
    else setFieldErr("sys-new-pwd", "");
    if (nw !== cf) ok = setFieldErr("sys-cfm-pwd", "Passwords do not match.") && ok;
    else setFieldErr("sys-cfm-pwd", "");
    if (!ok) return;
    var payload = { module1: "loginAuth", newPwd: MinCrypto.encodeBase64Utf8(nw) };
    if (state.hasPwd) payload.oldPwd = MinCrypto.encodeBase64Utf8($("sys-old-pwd").value);
    apiPost("pwd", $("btn-save-pwd"), "goform/setSysTools", payload, function (res) {
      $("sys-old-pwd").value = ""; $("sys-new-pwd").value = ""; $("sys-cfm-pwd").value = "";
      handleSaveResp(res, "system", loadSystem);
    });
  }
  function loadSyslog() {
    var btn = $("btn-load-log");
    setBusy(btn, true);
    xhrRaw("GET", "/cgi-bin/DownloadSyslog/RouterSystem.log?random=" + Math.random(), null, null, function (txt) {
      setBusy(btn, false);
      var pre = $("syslog-out");
      pre.textContent = txt.trim() || "System log is empty.";
      pre.scrollTop = pre.scrollHeight;
    }, function () {
      setBusy(btn, false);
      $("syslog-out").textContent = "Unable to read syslog.";
    });
  }
  function startUpgradeCountdown(seconds) {
    var bar = $("fw-prog-bar");
    var txt = $("fw-prog-txt");
    var left = seconds;
    var iv = setInterval(function () {
      left--;
      var pct = Math.min(100, Math.round(((seconds - left) / seconds) * 100));
      bar.value = pct;
      txt.textContent = "Flashing & rebooting… " + left + "s remaining.";
      if (left <= 0) {
        clearInterval(iv);
        txt.textContent = "Verifying CustomWiFi console is back online…";
        waitForMinimalOsAndNavigate("", 500);
      }
    }, 1000);
  }
  function doUpgrade() {
    var f = $("fw-file").files && $("fw-file").files[0];
    if (!f) return toast("Choose a .bin firmware file first.", "err");
    openModal({
      title: "Flash Firmware Image?",
      message: "File: " + f.name + " (" + f.size + " bytes). Do NOT unplug power or Ethernet during flashing.",
      requireWord: "CONFIRM",
      okLabel: "Flash Firmware",
      danger: true,
      onConfirm: function () {
        var btn = $("btn-upg");
        setBusy(btn, true);
        setHidden($("fw-progress"), false);
        $("fw-prog-bar").value = 5;
        $("fw-prog-txt").textContent = "Uploading " + f.name + "…";
        var fd = new FormData();
        fd.append("upgradeFile", f);
        xhrRaw("POST", "./cgi-bin/upgrade", fd, null, function (txt) {
          setBusy(btn, false);
          var res = {}; try { res = JSON.parse(txt); } catch (e) {}
          var c = String(res.errCode || "");
          if (c === "100") {
            $("fw-prog-bar").value = 15;
            startUpgradeCountdown(58);
          } else {
            setHidden($("fw-progress"), true);
            if (c === "201") toast("Invalid firmware image — router unchanged.", "err");
            else if (c === "203") toast("Image exceeds 1 MiB flash capacity.", "err");
            else toast("Upgrade rejected (code " + c + ").", "err");
          }
        }, function () {
          setBusy(btn, false);
          setHidden($("fw-progress"), true);
          toast("Firmware upload failed.", "err");
        }, function (pct) {
          $("fw-prog-bar").value = Math.min(50, Math.round(pct / 2));
        });
      }
    });
  }
  function doRestoreCfg() {
    var f = $("cfg-file").files && $("cfg-file").files[0];
    if (!f) return toast("Choose a RouterCfm.cfg backup file first.", "err");
    openModal({
      title: "Restore Configuration Backup?",
      message: "Importing " + f.name + " will overwrite current settings and restart (~35s).",
      okLabel: "Restore & Reboot",
      danger: true,
      onConfirm: function () {
        var btn = $("btn-restore-cfg");
        setBusy(btn, true);
        var fd = new FormData();
        fd.append("inportFile", f);
        xhrRaw("POST", "./cgi-bin/UploadCfg", fd, null, function (txt) {
          setBusy(btn, false);
          var res = {}; try { res = JSON.parse(txt); } catch (e) {}
          handleSaveResp(res, "system");
        }, function () {
          setBusy(btn, false);
          toast("Configuration upload failed.", "err");
        });
      }
    });
  }
  function submitInlineLogin(ev) {
    ev.preventDefault();
    var raw = $("login-pass").value;
    if (!setFieldErr("login-pass", !raw ? "Enter administrator password." : "")) return;
    var hash = MinCrypto.hexMd5(MinCrypto.encodeBase64Utf8(raw) + state.loginSalt);
    var form = safeEl("form");
    form.method = "POST";
    form.action = "/login/Auth";
    var inp = safeEl("input");
    inp.type = "hidden";
    if (MinCrypto.aesEnabled) {
      inp.name = "__enc";
      inp.value = MinCrypto.encryptWire("password=" + encodeURIComponent(hash));
    } else {
      inp.name = "password";
      inp.value = hash;
    }
    form.appendChild(inp);
    document.body.appendChild(form);
    form.submit();
  }
  function doLogout(btn) {
    apiPost("logout", btn, "goform/loginOut", { action: "loginout" }, function () {
      location.href = "./login.html";
    });
  }
    function applyTheme(dark) {
    if (dark) document.documentElement.setAttribute("data-theme", "dark");
    else document.documentElement.removeAttribute("data-theme");
    try { localStorage.setItem("cw-theme", dark ? "dark" : "light"); } catch (e) {}
    var label = dark ? "☀️ Day Mode" : "🌙 Night Mode";
    if ($("btn-theme")) { $("btn-theme").textContent = label; $("btn-theme").setAttribute("aria-pressed", dark ? "true" : "false"); }
    if ($("btn-theme-mob")) { $("btn-theme-mob").textContent = dark ? "☀️" : "🌙"; $("btn-theme-mob").setAttribute("aria-pressed", dark ? "true" : "false"); }
  }
  function initTheme() {
    var dark = false;
    try { dark = localStorage.getItem("cw-theme") === "dark"; } catch (e) {}
    applyTheme(dark);
    var toggle = function () { applyTheme(document.documentElement.getAttribute("data-theme") !== "dark"); };
    if ($("btn-theme")) $("btn-theme").onclick = toggle;
    if ($("btn-theme-mob")) $("btn-theme-mob").onclick = toggle;
  }
  var lastActivity = Date.now(), idleWarned = false;
  function sessionKeepAlive() {
    // Ping a light endpoint every minute so the router session stays alive
    // for at least 15 minutes idle (backend may still enforce its own cap).
    setInterval(function () {
      if (document.hidden) return;
      xhrRaw("GET", "goform/getHomePageInfo?random=" + Math.random() + "&modules=loginAuth", null, null, function (txt) {
        if (txt.indexOf("<html") !== -1) showInlineLogin("Session timed out. Please unlock the console.");
      }, function () {});
      if (Date.now() - lastActivity > 14 * 60 * 1000 && !idleWarned) {
        idleWarned = true;
        toast("Still there? Your session is being kept alive — tap anywhere to continue.", "ok");
      }
    }, 60000);
    ["click", "keydown", "touchstart"].forEach(function (ev) {
      document.addEventListener(ev, function () { lastActivity = Date.now(); idleWarned = false; }, true);
    });
  }
  function init() {
    initTheme();
    sessionKeepAlive();
    showStatusSkeletons();
    renderHub();
    $("hub-search").oninput = renderHub;
    if ("serviceWorker" in navigator && window.isSecureContext) {
      navigator.serviceWorker.register("./sw.js").catch(function () {});
    }
    for (var i = 0; i < TABS.length; i++) {
      (function (idx, name) {
        var btn = $("t-" + name);
        if (!btn) return;
        btn.onclick = function () { requestTabSwitch(name); };
        btn.onkeydown = function (ev) {
          var k = ev.key || ev.keyCode;
          var next = -1;
          if (k === "ArrowRight" || k === "ArrowDown" || k === 39 || k === 40) next = (idx + 1) % TABS.length;
          else if (k === "ArrowLeft" || k === "ArrowUp" || k === 37 || k === 38) next = (idx - 1 + TABS.length) % TABS.length;
          else if (k === "Home" || k === 36) next = 0;
          else if (k === "End" || k === 35) next = TABS.length - 1;
          if (next === -1) return;
          ev.preventDefault();
          var guard = 0;
          while ($("t-" + TABS[next]).hidden && guard < TABS.length) {
            next = (next + ((k === "ArrowLeft" || k === "ArrowUp" || k === 37 || k === 38) ? -1 : 1) + TABS.length) % TABS.length;
            guard++;
          }
          $("t-" + TABS[next]).focus();
          requestTabSwitch(TABS[next]);
        };
      })(i, TABS[i]);
    }
    var panelForms = {
      devices: ["f-qos", "f-static"],
      wan: ["f-wan", "f-portfwd", "f-nat", "f-ddns"],
      wifi: ["f-wifi", "f-relay"],
      system: ["f-lan", "f-fw", "f-parent", "f-time", "f-pwd"]
    };
    for (var pKey in panelForms) {
      if (!Object.prototype.hasOwnProperty.call(panelForms, pKey)) continue;
      (function (pid, ids) {
        for (var j = 0; j < ids.length; j++) {
          var fm = $(ids[j]);
          if (!fm) continue;
          fm.addEventListener("input", function (ev) {
            if (ev.target && ev.target.id === "dev-search") return;
            state.dirtyPanels[pid] = true;
          });
          fm.addEventListener("change", function () { state.dirtyPanels[pid] = true; });
        }
      })(pKey, panelForms[pKey]);
    }
    var eyes = document.querySelectorAll("[data-eye]");
    for (var e = 0; e < eyes.length; e++) {
      eyes[e].onclick = function () {
        var inp = $(this.getAttribute("data-eye"));
        if (!inp) return;
        var show = inp.type === "password";
        inp.type = show ? "text" : "password";
        this.textContent = show ? "Hide" : "Show";
        this.setAttribute("aria-pressed", show ? "true" : "false");
      };
    }
    $("chk-auto-refresh").onchange = function () {
      state.autoRefresh = this.checked;
      if (state.autoRefresh) startPolling();
      else stopPolling();
    };
    document.addEventListener("visibilitychange", function () {
      if (document.hidden) stopPolling();
      else startPolling();
    });
    $("modal-cancel").onclick = closeModal;
    $("modal-ok").onclick = function () {
      var cb = state.modalOnOk;
      closeModal();
      if (cb) cb();
    };
    document.addEventListener("keydown", function (ev) {
      if ((ev.key === "Escape" || ev.keyCode === 27) && !$("modal-confirm").hidden) closeModal();
    });
    $("f-inline-login").onsubmit = submitInlineLogin;
    $("f-qos").onsubmit = function (ev) { ev.preventDefault(); submitQosList(null, true, $("btn-save-qos")); };
    $("f-static").onsubmit = function (ev) { ev.preventDefault(); saveStaticReservations(); };
    $("f-wan").onsubmit = function (ev) { ev.preventDefault(); saveWan(); };
    $("f-portfwd").onsubmit = function (ev) { ev.preventDefault(); savePortForwarding(); };
    $("f-nat").onsubmit = function (ev) { ev.preventDefault(); saveDmzUpnp(); };
    $("f-ddns").onsubmit = function (ev) { ev.preventDefault(); saveDdns(); };
    $("f-wifi").onsubmit = function (ev) { ev.preventDefault(); saveWifi(); };
    $("f-relay").onsubmit = function (ev) { ev.preventDefault(); saveRelay(); };
    $("f-lan").onsubmit = function (ev) { ev.preventDefault(); saveLan(); };
    $("f-fw").onsubmit = function (ev) { ev.preventDefault(); saveFirewallPanel(); };
    $("f-parent").onsubmit = function (ev) { ev.preventDefault(); saveParentControl(); };
    $("f-time").onsubmit = function (ev) { ev.preventDefault(); saveTimeSchedule(); };
    $("f-pwd").onsubmit = function (ev) { ev.preventDefault(); savePassword(); };
    $("f-fw-upg").onsubmit = function (ev) { ev.preventDefault(); };
    $("sys-new-pwd").oninput = validatePasswordMatch;
    $("sys-cfm-pwd").oninput = validatePasswordMatch;
    $("dev-search").oninput = renderDevicesTable;
    var sortBtns = document.querySelectorAll(".sort-btn");
    for (var s = 0; s < sortBtns.length; s++) {
      sortBtns[s].onclick = function () {
        var key = this.getAttribute("data-sort");
        if (state.qosSort.key === key) state.qosSort.asc = !state.qosSort.asc;
        else { state.qosSort.key = key; state.qosSort.asc = true; }
        renderDevicesTable();
      };
    }
    $("btn-export-dev").onclick = exportDevicesCsv;
    $("btn-refresh-dev").onclick = function () { state.dirtyPanels.devices = false; loadDevices(true); toast("Client list refreshed.", "ok"); };
    $("btn-reset-qos").onclick = function () { state.dirtyPanels.devices = false; loadDevices(true); };
    $("btn-add-static").onclick = addStaticEntry;
    $("btn-switch-wisp").onclick = function () { quickSwitchToWisp($("btn-switch-wisp")); };
    $("btn-stealth-wisp").onclick = function () { quickSwitchToWisp($("btn-stealth-wisp")); };
    $("wan-type").onchange = toggleWanFields;
    $("wan-mac-mode").onchange = toggleMacField;
    $("pf-tpl").onchange = function () {
      if (!this.value) return;
      var p = this.value.split("|");
      $("pf-name").value = p[0] || "";
      $("pf-ext").value = p[1] || "";
      $("pf-int").value = p[2] || "";
      $("pf-proto").value = p[3] || "tcp";
    };
    $("btn-add-pf").onclick = addPortRule;
    $("dmz-en").onchange = function () { setHidden($("dmz-ip-row"), !this.checked); };
    $("ddns-en").onchange = function () { setHidden($("ddns-fields"), !this.checked); };
    $("mac-mode").onchange = renderMacFilterTable;
    $("btn-add-mf").onclick = addMacFilterEntry;
    $("btn-mf-import").onclick = importOnlineToWhitelist;
    $("pc-url-mode").onchange = renderDomainFilterTable;
    $("btn-add-url").onclick = addDomainEntry;
    $("wf-sec").onchange = syncWifiPasswordRules;
    $("wsch-en").onchange = function () { setHidden($("wsch-fields"), !this.checked); };
    $("gv-en").onchange = function () { setHidden($("gv-fields"), !this.checked); };
    $("rl-mode").onchange = function () { setHidden($("rl-up"), this.value === "disabled" || this.value === "ap"); };
    $("rl-scan-btn").onclick = scanUpstream;
    $("btn-wps-pbc").onclick = function () {
      apiPost("wps", $("btn-wps-pbc"), "goform/setWifiWps", { action: "pbc" }, function (res) {
        if (String(res.errCode) === "0") toast("WPS pairing window open for 2 minutes.", "ok");
        else handleSaveResp(res, null);
      });
    };
    $("btn-go-pwd").onclick = function () { gotoFeature("system", "f-pwd", "sys-new-pwd"); };
    $("btn-load-log").onclick = loadSyslog;
    $("btn-upg").onclick = doUpgrade;
    $("btn-restore-cfg").onclick = doRestoreCfg;
    $("btn-clone-quick").onclick = function () {
      if (!state.wanAdv.macHost) return toast("Host MAC unavailable.", "err");
      apiPost("macclone", $("btn-clone-quick"), "goform/setMacClone", {
        module1: "wanAdvCfg", macClone: "clone", wanMAC: state.wanAdv.macHost
      }, function (res) { handleSaveResp(res, null, loadStatus); });
    };
    $("btn-reboot").onclick = function () {
      openModal({
        title: "Reboot Router?",
        message: "Active connections will pause for ~35 seconds while the router restarts.",
        okLabel: "Reboot Now",
        danger: false,
        onConfirm: function () {
          apiPost("reboot", $("btn-reboot"), "goform/sysReboot", { module1: "sysOperate", action: "reboot" }, function (res) {
            handleSaveResp(res, null);
          });
        }
      });
    };
    $("btn-reset").onclick = function () {
      openModal({
        title: "Factory Reset Router?",
        message: "This erases ALL settings (Wi-Fi, password, WAN, speed limits) and resets to 192.168.0.1.",
        requireWord: "RESET",
        okLabel: "Erase & Reset",
        danger: true,
        onConfirm: function () {
          apiPost("reset", $("btn-reset"), "goform/sysRestore", { module1: "sysOperate", action: "restore" }, function (res) {
            handleSaveResp(res, null, null, "192.168.0.1");
          });
        }
      });
    };
    $("btn-logout").onclick = function () { doLogout($("btn-logout")); };
    $("btn-logout-mob").onclick = function () { doLogout($("btn-logout-mob")); };
    apiGet("goform/getHomePageInfo?random=" + Math.random() + "&modules=" + encodeURIComponent("loginAuth,wifiRelay"), function (d) {
      state.hasPwd = !!(d.loginAuth && d.loginAuth.hasLoginPwd === "true");
      setHidden($("btn-logout"), !state.hasPwd);
      setHidden($("btn-logout-mob"), !state.hasPwd);
      setHidden($("nopwd-bar"), state.hasPwd);
      state.relayMode = (d.wifiRelay && d.wifiRelay.wifiRelayType) || "disabled";
      syncModeHeaders();
      activateTab(state.relayMode === "ap" ? "wifi" : "status");
    }, function () {
      activateTab("status");
    });
  }
  document.addEventListener("DOMContentLoaded", init);
})();
