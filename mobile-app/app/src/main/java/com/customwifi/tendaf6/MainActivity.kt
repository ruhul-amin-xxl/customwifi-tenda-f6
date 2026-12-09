package com.customwifi.tendaf6

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import java.util.concurrent.Executors

/**
 * CustomWiFi — Companion Android App for Tenda F6 Minimal OS (http://customwifi.com/)
 * Created by Ruhul Amin Bokshi
 */
class MainActivity : AppCompatActivity() {

    private lateinit var statusDot: View
    private lateinit var hostLabel: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var webView: WebView
    private lateinit var offlinePanel: ScrollView
    private lateinit var offlineDetail: TextView
    private lateinit var inputHost: EditText

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var activeBaseUrl: String = "http://${RouterDiscovery.DEFAULT_HOST}/"

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val cb = filePathCallback
            filePathCallback = null
            if (cb == null) return@registerForActivityResult
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val data = result.data
                val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
                    ?: data?.data?.let { arrayOf(it) }
                cb.onReceiveValue(uris)
            } else {
                cb.onReceiveValue(null)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusDot = findViewById(R.id.statusDot)
        hostLabel = findViewById(R.id.hostLabel)
        progressBar = findViewById(R.id.progressBar)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        webView = findViewById(R.id.webView)
        offlinePanel = findViewById(R.id.offlinePanel)
        offlineDetail = findViewById(R.id.offlineDetail)
        inputHost = findViewById(R.id.inputHost)

        findViewById<Button>(R.id.btnSwitch).setOnClickListener { showRouterPickerDialog() }
        findViewById<Button>(R.id.btnAbout).setOnClickListener { showAboutDialog() }
        findViewById<Button>(R.id.btnAutoFind).setOnClickListener { autoDiscoverAndLoad() }
        findViewById<Button>(R.id.btnConnectManual).setOnClickListener {
            connectManualHost(inputHost.text.toString())
        }

        setupWebView()
        setupBackNavigation()

        swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.accent_cyan))
        swipeRefresh.setOnRefreshListener {
            if (offlinePanel.visibility == View.VISIBLE) {
                autoDiscoverAndLoad()
            } else {
                webView.reload()
            }
        }

        // Handle deep link http://customwifi.com/ or auto-discover on startup
        val deepLinkHost = intent?.data?.host
        val saved = getSavedBaseUrl()
        activeBaseUrl = when {
            !deepLinkHost.isNullOrBlank() -> RouterDiscovery.normalizeBaseUrl(deepLinkHost)
                ?: "http://${RouterDiscovery.DEFAULT_HOST}/"
            !saved.isNullOrBlank() -> saved
            else -> "http://${RouterDiscovery.DEFAULT_HOST}/"
        }
        inputHost.setText(Uri.parse(activeBaseUrl).host ?: RouterDiscovery.DEFAULT_HOST)
        autoDiscoverAndLoad()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            allowFileAccess = false
            allowContentAccess = true
            builtInZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                    swipeRefresh.isRefreshing = false
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                return try {
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    filePathCallback = null
                    Toast.makeText(this@MainActivity, "Unable to open file picker.", Toast.LENGTH_SHORT).show()
                    false
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                if (uri.scheme == "http" || uri.scheme == "https") {
                    val reqHost = uri.host ?: return false
                    val activeHost = Uri.parse(activeBaseUrl).host
                    // Keep local router navigation inside the app; open external links in browser
                    if (reqHost.equals(activeHost, ignoreCase = true) ||
                        reqHost.equals(RouterDiscovery.DEFAULT_HOST, ignoreCase = true) ||
                        reqHost.equals("www.${RouterDiscovery.DEFAULT_HOST}", ignoreCase = true) ||
                        reqHost.startsWith("192.168.") ||
                        reqHost.startsWith("10.")
                    ) {
                        return false
                    }
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    return true
                }
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                swipeRefresh.isRefreshing = false
                if (!url.isNullOrBlank() && !url.startsWith("about:")) {
                    // Guard against stale DNS cache redirecting customwifi.com to an upstream stock Tenda main router
                    val title = view?.title.orEmpty()
                    if (title.equals("Tenda | LOGIN", ignoreCase = true)) {
                        view?.clearCache(true)
                        clearSavedBaseUrl()
                        Toast.makeText(
                            this@MainActivity,
                            "Detected upstream main router — re-routing to Tenda F6 Minimal OS…",
                            Toast.LENGTH_SHORT
                        ).show()
                        autoDiscoverAndLoad()
                        return
                    }
                    setConnectedUi(currentDisplayLabel.ifBlank { Uri.parse(url).host ?: activeBaseUrl })
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    swipeRefresh.isRefreshing = false
                    showOfflineUi("Could not reach ${activeBaseUrl.trimEnd('/')} (${error?.description ?: "offline"}). Tap Auto-Find or enter your router IP.")
                }
            }
        }

        // Handle Backup Config (RouterCfm.cfg), Syslog (RouterSystem.log), and CSV export downloads
        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            try {
                if (url.startsWith("blob:") || url.startsWith("data:")) {
                    exportBlobOrDataUrl(url, mimetype ?: "text/csv")
                    return@setDownloadListener
                }
                val filename = URLUtil.guessFileName(url, contentDisposition, mimetype)
                val req = DownloadManager.Request(Uri.parse(url)).apply {
                    setMimeType(mimetype)
                    val cookies = CookieManager.getInstance().getCookie(url)
                    if (!cookies.isNullOrBlank()) addRequestHeader("Cookie", cookies)
                    addRequestHeader("User-Agent", userAgent)
                    setTitle(filename)
                    setDescription("Downloaded from Tenda F6 Minimal OS")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
                }
                val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                dm.enqueue(req)
                Toast.makeText(this, "Downloading $filename to Downloads…", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Download failed.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun exportBlobOrDataUrl(url: String, mimeType: String) {
        if (url.startsWith("data:")) {
            val payload = Uri.decode(url.substringAfter(',', ""))
            shareTextPayload(payload, mimeType)
            return
        }
        val escaped = url.replace("\\", "\\\\").replace("'", "\\'")
        webView.evaluateJavascript(
            "(function(){var x=new XMLHttpRequest();x.open('GET','$escaped',false);x.send(null);return x.responseText||'';})()"
        ) { rawJson ->
            val text = try {
                org.json.JSONTokener(rawJson).nextValue()?.toString() ?: ""
            } catch (_: Exception) {
                ""
            }
            if (text.isNotEmpty()) {
                shareTextPayload(text, mimeType)
            } else {
                Toast.makeText(this, "Unable to export CSV.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun shareTextPayload(content: String, mimeType: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "text/csv" }
            putExtra(Intent.EXTRA_SUBJECT, "tenda-f6-devices.csv")
            putExtra(Intent.EXTRA_TEXT, content)
        }
        startActivity(Intent.createChooser(send, "Save or Share Device List CSV"))
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (offlinePanel.visibility == View.GONE && webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    private var currentDisplayLabel: String = RouterDiscovery.DEFAULT_HOST

    private fun connectManualHost(rawHost: String) {
        val normalized = RouterDiscovery.normalizeBaseUrl(rawHost)
        if (normalized == null) {
            Toast.makeText(this, "Enter a valid host or IP (e.g. 192.168.0.109)", Toast.LENGTH_SHORT).show()
            return
        }
        val host = Uri.parse(normalized).host.orEmpty()
        if (host.equals(RouterDiscovery.DEFAULT_HOST, ignoreCase = true) ||
            host.equals("www.${RouterDiscovery.DEFAULT_HOST}", ignoreCase = true)
        ) {
            autoDiscoverAndLoad()
            return
        }
        swipeRefresh.isRefreshing = true
        ioExecutor.execute {
            val isMinimalOs = RouterDiscovery.probeMinimalOsRouter(normalized)
            runOnUiThread {
                swipeRefresh.isRefreshing = false
                if (isMinimalOs) {
                    saveBaseUrl(normalized)
                    loadRouterUrl(normalized, host)
                } else {
                    Toast.makeText(
                        this,
                        "$host is NOT running Tenda F6 Minimal OS (may be your main router). Tap Auto-Find!",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun autoDiscoverAndLoad() {
        hostLabel.text = getString(R.string.connecting)
        statusDot.setBackgroundColor(ContextCompat.getColor(this, R.color.warn_amber))
        swipeRefresh.isRefreshing = true
        val saved = getSavedBaseUrl()
        ioExecutor.execute {
            val found = RouterDiscovery.discoverMinimalOs(applicationContext, saved)
            runOnUiThread {
                swipeRefresh.isRefreshing = false
                if (found != null) {
                    val persistUrl = found.verifiedIp?.let { "http://$it/" } ?: found.loadUrl
                    saveBaseUrl(persistUrl)
                    webView.clearCache(false)
                    loadRouterUrl(found.loadUrl, found.displayLabel)
                } else {
                    clearSavedBaseUrl()
                    val gw = RouterDiscovery.getWifiGatewayIp(applicationContext)
                    val hint = if (gw != null) {
                        "Scanned LAN around $gw but could not reach Tenda F6 Minimal OS. Make sure your F6 is powered on and connected to this Wi-Fi network."
                    } else {
                        getString(R.string.offline_hint)
                    }
                    showOfflineUi(hint)
                }
            }
        }
    }

    private fun loadRouterUrl(baseUrl: String, displayLabel: String = "") {
        activeBaseUrl = baseUrl
        val host = Uri.parse(baseUrl).host ?: RouterDiscovery.DEFAULT_HOST
        currentDisplayLabel = displayLabel.ifBlank { host }
        inputHost.setText(host)
        hostLabel.text = currentDisplayLabel
        offlinePanel.visibility = View.GONE
        webView.loadUrl(baseUrl)
    }

    private fun setConnectedUi(host: String) {
        hostLabel.text = host
        statusDot.setBackgroundColor(ContextCompat.getColor(this, R.color.ok_green))
        offlinePanel.visibility = View.GONE
    }

    private fun showOfflineUi(message: String) {
        hostLabel.text = getString(R.string.offline_title)
        statusDot.setBackgroundColor(ContextCompat.getColor(this, R.color.warn_amber))
        offlineDetail.text = message
        offlinePanel.visibility = View.VISIBLE
    }

    private fun showRouterPickerDialog() {
        val edit = EditText(this).apply {
            hint = getString(R.string.host_hint)
            setText(Uri.parse(activeBaseUrl).host ?: RouterDiscovery.DEFAULT_HOST)
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Router Address")
            .setMessage("Default: http://customwifi.com/\nOr enter your router LAN IP (e.g. 192.168.0.108).")
            .setView(edit)
            .setPositiveButton("Connect") { _, _ ->
                connectManualHost(edit.text.toString())
            }
            .setNeutralButton("Auto-Find") { _, _ -> autoDiscoverAndLoad() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAboutDialog() {
        AlertDialog.Builder(this)
            .setTitle("CustomWiFi — Tenda F6 Control")
            .setMessage(
                "Companion app for Tenda F6 Minimal OS (RTL8196E + RTL8192ER).\n\n" +
                    "Default Login Link: http://customwifi.com/\n" +
                    "Active Router: $activeBaseUrl\n\n" +
                    "Created by Ruhul Amin Bokshi"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun getSavedBaseUrl(): String? =
        getSharedPreferences("customwifi_prefs", MODE_PRIVATE).getString("router_url", null)

    private fun saveBaseUrl(url: String) {
        getSharedPreferences("customwifi_prefs", MODE_PRIVATE)
            .edit()
            .putString("router_url", url)
            .apply()
    }

    private fun clearSavedBaseUrl() {
        getSharedPreferences("customwifi_prefs", MODE_PRIVATE)
            .edit()
            .remove("router_url")
            .apply()
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        super.onDestroy()
    }
}
