package app.mhstoday.shared

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The few MHS Today endpoints Simple mode uses, read the same way the site's own pages read them:
 *   GET /api/calendar   the school calendar (public)
 *   GET /api/me         who you are, if signed in
 *   GET /api/classes    your classes (signed in)
 *   POST /api/logout    ends this watch's session
 * Signed in means sending the site's session cookie, which the app was given once (pasted, or sent over adb).
 */
object Api {
    const val BASE = "https://mhstoday.com"
    /** The site's session cookie: __Host-mhs_sid over https (src/app.js, SID). */
    const val COOKIE = "__Host-mhs_sid"

    /** Set by each app ("MHS-Today-Watch/1.3 (Wear OS)", "MHS-Today/1.0 (Android)"). */
    @Volatile var userAgent: String = "MHS-Today"

    class HttpError(val status: Int, message: String) : IOException(message)

    /** The raw answer to [method] [path] (with [body], JSON, for POST/PUT/DELETE): its JSON text. */
    fun send(method: String, path: String, token: String?, body: String? = null): String {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.useCaches = false
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("X-Requested-With", "mhs") // what the site's pages send (its CSRF check)
            conn.setRequestProperty("User-Agent", userAgent)
            if (token != null) conn.setRequestProperty("Cookie", "$COOKIE=$token")
            if (method != "GET") {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write((body ?: "{}").toByteArray()) }
            }
            val status = conn.responseCode
            val text = (if (status in 200..299) conn.inputStream else conn.errorStream)?.use { it.bufferedReader().readText() } ?: ""
            if (status !in 200..299) {
                val msg = try { JSONObject(text).optString("error") } catch (_: Exception) { "" }
                throw HttpError(status, msg.ifEmpty { "Something went wrong ($status)" })
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    /** [send], read as JSON: a JSONObject, a JSONArray, or JSONObject.NULL for an empty answer. */
    fun call(method: String, path: String, token: String?, body: String? = null): Any {
        val text = send(method, path, token, body)
        return if (text.isBlank()) JSONObject.NULL else org.json.JSONTokener(text).nextValue()
    }

    private fun request(method: String, path: String, token: String?): JSONObject =
        (try { call(method, path, token) } catch (_: org.json.JSONException) { null }) as? JSONObject ?: JSONObject()

    fun calendar(): JSONObject = request("GET", "/api/calendar", null)
    fun me(token: String?): JSONObject = request("GET", "/api/me", token)
    fun classes(token: String): JSONObject = request("GET", "/api/classes", token)
    fun logout(token: String) { request("POST", "/api/logout", token) }

    /**
     * The session from whatever was pasted: the cookie's value, "__Host-mhs_sid=value", or a whole
     * Cookie header copied from the browser. Null when it can't be one (the site's are 43 characters).
     */
    fun cleanToken(input: String?): String? {
        if (input == null) return null
        var s = input.trim().trim('"', '\'')
        val named = Regex("""(?:^|[;\s])(?:__Host-)?mhs_sid=([^;\s]+)""").find(s)
        if (named != null) s = named.groupValues[1]
        s = java.net.URLDecoder.decode(s, "UTF-8")
        return s.takeIf { Regex("""[A-Za-z0-9_-]{20,100}""").matches(it) }
    }
}
