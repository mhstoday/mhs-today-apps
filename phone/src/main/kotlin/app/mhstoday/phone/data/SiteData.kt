package app.mhstoday.phone.data

import android.content.Context
import app.mhstoday.common.Repo
import app.mhstoday.shared.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * The site's data, read the way its own pages read it (the same /api endpoints, with your session), and
 * saved on the phone as it comes in: with no connection the pages show the saved copy, as the site's own
 * offline copy does. Signing out forgets it.
 */
class SiteData private constructor(context: Context) {
    private val repo = Repo.get(context)
    private val dir = File(context.filesDir, "site")
    private val app = context.applicationContext

    class NotSignedIn : IOException("Sign in to see this.")

    /** [value] from mhstoday.com, or from the copy saved at [savedAt] when it couldn't be reached. */
    class Result(val value: Any, val savedAt: Long?)

    suspend fun get(path: String): Result = withContext(Dispatchers.IO) {
        if (Demo.on) Demo.get(app, path)?.let { return@withContext Result(it, null) }
        val token = repo.session
        val f = file(path)
        try {
            val text = Api.send("GET", path, token)
            dir.mkdirs()
            val tmp = File(dir, f.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            Result(parse(text), null)
        } catch (e: Api.HttpError) {
            if (e.status == 401) {
                if (token != null) repo.sessionEnded()
                throw NotSignedIn()
            }
            throw e
        } catch (e: IOException) {
            if (f.exists()) Result(parse(f.readText()), f.lastModified())
            else throw IOException("You're offline, and this page hasn't been saved on the phone yet.")
        }
    }

    /** A change (POST, PUT, DELETE): needs the connection. */
    suspend fun send(method: String, path: String, body: JSONObject? = null): Any = withContext(Dispatchers.IO) {
        if (Demo.on) return@withContext JSONObject() // the preview: nothing is sent
        val token = repo.session ?: throw NotSignedIn()
        try {
            parse(Api.send(method, path, token, body?.toString()))
        } catch (e: Api.HttpError) {
            if (e.status == 401) { repo.sessionEnded(); throw NotSignedIn() }
            throw e
        } catch (e: IOException) {
            throw IOException("Can't reach mhstoday.com. Check your connection and try again.")
        }
    }

    /** A picture from the site (a profile photo waiting for approval), signed in; null if it can't be had. */
    suspend fun bytes(path: String): ByteArray? = withContext(Dispatchers.IO) {
        if (Demo.on) return@withContext null
        try {
            val conn = java.net.URL(Api.BASE + path).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 15_000; conn.readTimeout = 20_000
            conn.setRequestProperty("User-Agent", Api.userAgent)
            repo.session?.let { conn.setRequestProperty("Cookie", "${Api.COOKIE}=$it") }
            try { if (conn.responseCode == 200) conn.inputStream.use { it.readBytes() } else null } finally { conn.disconnect() }
        } catch (_: Exception) { null }
    }

    fun forget() { dir.deleteRecursively() }

    private fun parse(text: String): Any = if (text.isBlank()) JSONObject() else JSONTokener(text).nextValue()

    private fun file(path: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.json")
    }

    companion object {
        @Volatile private var instance: SiteData? = null
        fun get(context: Context): SiteData = instance ?: synchronized(this) {
            instance ?: SiteData(context.applicationContext).also { instance = it }
        }
    }
}

/** Reading the answers: each page asks for what it needs, and the oldest saved copy it used is remembered. */
class Fetch(private val site: SiteData) {
    var savedAt: Long? = null
        private set

    suspend fun get(path: String): Any {
        val r = site.get(path)
        r.savedAt?.let { savedAt = minOf(savedAt ?: it, it) }
        return r.value
    }

    suspend fun obj(path: String): JSONObject = get(path) as? JSONObject ?: JSONObject()
    suspend fun arr(path: String): JSONArray = get(path) as? JSONArray ?: JSONArray()

    /** Something a page can do without (Google Tasks, the lunch menu): null when it fails. */
    suspend fun <T> maybe(block: suspend Fetch.() -> T): T? = try { block() } catch (e: SiteData.NotSignedIn) { throw e } catch (_: Exception) { null }
}

// small helpers for org.json
fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).mapNotNull { opt(it)?.toString() }
