package com.customwifi.tendaf6

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

/** Thrown when the router session is missing/expired; UI routes back to login. */
class SessionExpiredException(message: String = "Session expired. Please sign in again.") :
    IOException(message)

/** Thrown for a wrong admin password / lockout during login. */
class LoginFailedException(message: String) : IOException(message)

/**
 * Direct native client for the Tenda F6 eCos goform APIs.
 * No WebView anywhere: login, session cookie, AES __enc POST transport and
 * JSON module reads are all implemented here, mirroring overlay/www/app.js.
 */
class RouterApi(baseUrl: String) {

    /** Normalized "http://host/" base. */
    var baseUrl: String = normalize(baseUrl)
        private set

    private val cookies = LinkedHashMap<String, String>()

    @Volatile
    var loggedIn: Boolean = false
        private set

    fun setBaseUrl(raw: String) {
        baseUrl = normalize(raw)
        cookies.clear()
        loggedIn = false
    }

    // ------------------------------------------------------------------ login

    /**
     * Full stock login flow:
     *  1. GET  goform/getstok            -> {"random":"<32 hex salt>"}
     *  2. hash = md5(base64(password) + salt)
     *  3. POST /login/Auth  __enc=AES_salt("password=<hash>")
     *     302 -> /index.html (ok, Set-Cookie: ecos_pw=...) or /login.html?<code>
     */
    fun login(password: String) {
        val salt = fetchSalt()
        val hash = TendaCrypto.loginPasswordHash(password, salt)
        val body = "__enc=" + urlEncode(TendaCrypto.encryptWire("password=" + urlEncode(hash), salt))
        val resp = rawRequest("POST", "login/Auth", body, "application/x-www-form-urlencoded")
        val location = resp.location.orEmpty()
        when {
            location.contains("index.html") || (resp.code in 200..299 && !location.contains("login")) -> {
                loggedIn = true
            }
            location.contains("login.html?1") && !Regex("""login\.html\?1[0-4]""").containsMatchIn(location) ->
                throw LoginFailedException("Incorrect administrator password.")
            Regex("""login\.html\?1[0-4]""").containsMatchIn(location) -> {
                val left = location.substringAfter("login.html?").take(2).toIntOrNull()?.minus(10) ?: 0
                throw LoginFailedException(
                    if (left > 0) "Incorrect password ($left attempt(s) remaining)."
                    else "Locked for 3 minutes after 5 failed attempts."
                )
            }
            location.contains("login.html?2") || location.contains("login.html?3") ->
                throw LoginFailedException("Maximum 4 concurrent admin sessions reached.")
            else -> throw LoginFailedException("Login failed (HTTP ${resp.code}).")
        }
    }

    fun fetchSalt(): String {
        val resp = rawRequest("GET", "goform/getstok?random=" + Math.random(), null, null)
        if (resp.code !in 200..299) throw IOException("Router did not answer (HTTP ${resp.code}).")
        return JSONObject(resp.body).optString("random")
    }

    fun logout() {
        runCatching { postForm("goform/loginOut", linkedMapOf("action" to "loginout")) }
        cookies.clear()
        loggedIn = false
    }

    // ------------------------------------------------------------- goform I/O

    /** GET a goform module bundle, e.g. getJson("goform/getStatus", "internetStatus,systemInfo"). */
    fun getJson(path: String, modules: String): JSONObject {
        val url = path + "?random=" + Math.random() + "&modules=" + urlEncode(modules)
        val resp = rawRequest("GET", url, null, null)
        return parseJsonResponse(resp)
    }

    fun getText(path: String): String {
        val resp = rawRequest("GET", path, null, null)
        if (resp.code == 401 || resp.code == 403) throw SessionExpiredException()
        if (resp.code !in 200..399) throw IOException("Request failed (HTTP ${resp.code}).")
        if (resp.body.contains("<!DOCTYPE") || resp.body.contains("<html")) throw SessionExpiredException()
        return resp.body
    }

    /**
     * POST a form to a goform setter using the AES __enc transport with the
     * static key (same as a freshly loaded web console page).
     * Returns the router errCode string ("" when the router did not confirm).
     */
    fun postForm(path: String, fields: Map<String, String>): String {
        val plain = fields.entries.joinToString("&") { (k, v) -> urlEncode(k) + "=" + urlEncode(v) }
        val body = "__enc=" + urlEncode(TendaCrypto.encryptWire(plain))
        val resp = rawRequest("POST", path, body, "application/x-www-form-urlencoded")
        val json = parseJsonResponse(resp)
        return if (json.has("errCode")) json.optString("errCode") else ""
    }

    /** Multipart upload for ./cgi-bin/upgrade (upgradeFile) and ./cgi-bin/UploadCfg (inportFile). */
    fun uploadFile(path: String, fieldName: String, fileName: String, bytes: ByteArray): String {
        val boundary = "----CustomWiFi" + System.currentTimeMillis()
        val head = ("--$boundary\r\n" +
            "Content-Disposition: form-data; name=\"$fieldName\"; filename=\"$fileName\"\r\n" +
            "Content-Type: application/octet-stream\r\n\r\n").toByteArray(Charsets.UTF_8)
        val tail = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
        val resp = rawRequestBytes(
            "POST", path, head + bytes + tail,
            "multipart/form-data; boundary=$boundary"
        )
        val json = parseJsonResponse(resp)
        return if (json.has("errCode")) json.optString("errCode") else ""
    }

    fun downloadBytes(path: String): ByteArray {
        val conn = open(path)
        try {
            conn.requestMethod = "GET"
            applyCookies(conn)
            val code = conn.responseCode
            storeCookies(conn)
            if (code == 401 || code == 403) throw SessionExpiredException()
            if (code !in 200..399) throw IOException("Download failed (HTTP $code).")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun parseJsonResponse(resp: Resp): JSONObject {
        if (resp.code == 401 || resp.code == 403) throw SessionExpiredException()
        if (resp.code !in 200..399) throw IOException("Router request failed (HTTP ${resp.code}).")
        val text = resp.body.trim()
        if (text.contains("<!DOCTYPE") || text.contains("<html")) throw SessionExpiredException()
        return try {
            JSONObject(text)
        } catch (e: Exception) {
            // Empty/non-JSON body: router did not confirm (web UI shows the same).
            JSONObject().put("errCode", "")
        }
    }

    private data class Resp(val code: Int, val body: String, val location: String?)

    private fun rawRequest(method: String, path: String, body: String?, contentType: String?): Resp =
        rawRequestBytes(method, path, body?.toByteArray(Charsets.UTF_8), contentType)

    private fun rawRequestBytes(method: String, path: String, body: ByteArray?, contentType: String?): Resp {
        val conn = open(path)
        try {
            conn.requestMethod = method
            applyCookies(conn)
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
            if (body != null) {
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            storeCookies(conn)
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return Resp(code, text, conn.getHeaderField("Location"))
        } finally {
            conn.disconnect()
        }
    }

    private fun open(path: String): HttpURLConnection {
        val url = URL(baseUrl + path.trimStart('/'))
        return (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 12000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Accept", "application/json, text/plain, */*")
        }
    }

    private fun applyCookies(conn: HttpURLConnection) {
        if (cookies.isNotEmpty()) {
            conn.setRequestProperty(
                "Cookie",
                cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
            )
        }
    }

    private fun storeCookies(conn: HttpURLConnection) {
        val headers = conn.headerFields ?: return
        for ((name, values) in headers) {
            if (name != null && name.equals("Set-Cookie", ignoreCase = true)) {
                for (value in values) {
                    val pair = value.substringBefore(';').trim()
                    val eq = pair.indexOf('=')
                    if (eq > 0) cookies[pair.substring(0, eq)] = pair.substring(eq + 1)
                }
            }
        }
    }

    companion object {
        fun normalize(raw: String): String {
            var s = raw.trim()
            if (s.isEmpty()) s = "192.168.1.1"
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            if (!s.endsWith("/")) s += "/"
            return s
        }

        fun urlEncode(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        /** Human message for a goform errCode, mirroring the web console. */
        fun errMessage(code: String): String = when (code) {
            "0" -> "Changes applied."
            "100" -> "Router rebooting… reconnect in about 35 seconds."
            "101" -> "Session expired. Please sign in again."
            "2" -> "Current password is incorrect."
            "3" -> "Password cannot be empty."
            "201" -> "Invalid firmware image — router unchanged."
            "203" -> "Image exceeds 1 MiB flash capacity."
            "" -> "Router did not confirm this change (empty response). Settings may not be saved."
            else -> "Operation failed (code $code)."
        }

        fun isSuccess(code: String): Boolean = code == "0" || code == "100"
    }
}

/** Formatting helpers shared by UI and unit tests (mirror app.js fmtSpeed/fmtTime). */
object Fmt {
    fun speed(kbPerSec: String?): String {
        val kb = kbPerSec?.toDoubleOrNull() ?: 0.0
        return if (kb >= 1024) String.format("%.2f MB/s", kb / 1024)
        else String.format("%.1f KB/s", kb)
    }

    fun uptime(seconds: String?): String {
        var s = seconds?.toLongOrNull() ?: 0L
        val d = s / 86400; s %= 86400
        val h = s / 3600; s %= 3600
        val m = s / 60; s %= 60
        return buildString {
            if (d > 0) append("${d}d ")
            if (h > 0) append("${h}h ")
            if (m > 0) append("${m}m ")
            append("${s}s")
        }
    }

    fun mode(relayType: String?): String = when (relayType) {
        "client+ap" -> "Bridge Repeater"
        "wisp" -> "Private WISP"
        "ap" -> "Bridge AP"
        else -> "Private Router"
    }

    fun isIp(value: String): Boolean {
        val parts = value.trim().split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            p.isNotEmpty() && p.all { it.isDigit() } && (p.toIntOrNull() in 0..255)
        }
    }

    fun normMac(value: String?): String =
        value.orEmpty().trim().uppercase().replace('-', ':')

    fun isMac(value: String): Boolean =
        Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$").matches(normMac(value))

    /** QoS limit display: blank = unlimited (firmware sentinel >= 38401). */
    fun limitLabel(raw: String?): String {
        val n = raw?.toIntOrNull() ?: return "Unlimited"
        return if (n <= 0 || n >= 38401) "Unlimited" else "$n KB/s"
    }

    fun limitOut(raw: String): String {
        val n = raw.trim().toIntOrNull()
        return if (n == null || n <= 0 || n >= 38401) "38528" else n.toString()
    }

    fun percent(part: Double, whole: Double): Int =
        if (whole <= 0) 0 else ((part / whole) * 100).roundToInt().coerceIn(0, 100)
}
