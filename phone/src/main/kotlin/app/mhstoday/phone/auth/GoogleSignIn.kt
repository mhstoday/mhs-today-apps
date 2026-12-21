package app.mhstoday.phone.auth

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.browser.customtabs.CustomTabsIntent
import app.mhstoday.shared.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Sign in with Google", with the site's own sign-in and no change to it:
 *
 * 1. The app asks mhstoday.com to start a sign-in (/auth/google), as a browser would, and keeps the
 *    sign-in cookie it gets (which ties the sign-in to whoever started it).
 * 2. Google's page opens in a Chrome tab (Google doesn't allow its sign-in inside an app's own web view).
 * 3. Google sends the tab back to mhstoday.com/auth/google/callback: the app opens that link instead of
 *    Chrome (this needs "Open by default → mhstoday.com" on for the app, once), and finishes the sign-in
 *    itself, with its cookie. The site answers with a session of the app's own.
 */
object GoogleSignIn {
    /** The site can't hand the answer back to the app yet, and this phone doesn't open mhstoday.com links in the app. */
    class NeedsLinkSetting : IOException("One setting is needed first.")

    const val HOST = "mhstoday.com"
    private const val PENDING = "__Host-mhs_login" // the site's sign-in cookie (src/app.js, PENDING)
    private const val PREFS = "signin"
    private const val KEY_PENDING = "pending"
    private const val KEY_AT = "at"
    private const val MAX_AGE_MS = 10 * 60_000L // the site's sign-in cookie lasts 10 minutes

    /** Whether mhstoday.com's sign-in links open in the app (Android 12+ asks for this once). */
    fun linksAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true // older Android asks which app, each time
        val m = context.getSystemService(DomainVerificationManager::class.java) ?: return false
        val state = try { m.getDomainVerificationUserState(context.packageName) } catch (_: PackageManager.NameNotFoundException) { null } ?: return false
        return state.isLinkHandlingAllowed && (state.hostToStateMap[HOST] ?: DomainVerificationUserState.DOMAIN_STATE_NONE) != DomainVerificationUserState.DOMAIN_STATE_NONE
    }

    /** The app's "Open by default" settings, where mhstoday.com can be added. */
    fun openLinkSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:${context.packageName}"))
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Steps 1 and 2: start the site's sign-in and open Google's page. */
    suspend fun start(context: Context) {
        val google = withContext(Dispatchers.IO) {
            // app=1: the site hands Google's answer back through the app's own link (mhstoday://), so no setting
            // is needed. A site without that yet sends the answer to mhstoday.com, which needs "Open by default".
            val conn = open("/auth/google?app=1&next=index.html", null)
            try {
                conn.responseCode
                val location = conn.getHeaderField("Location") ?: throw IOException("mhstoday.com didn't answer. Try again in a minute.")
                if (!location.startsWith("https://accounts.google.com/")) throw IOException(errorText(location))
                val handedBack = Uri.parse(location).getQueryParameter("state")?.startsWith("app.") == true
                if (!handedBack && !linksAllowed(context)) throw NeedsLinkSetting()
                val pending = cookie(conn, PENDING) ?: throw IOException("mhstoday.com didn't start the sign-in. Try again.")
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_PENDING, pending).putLong(KEY_AT, System.currentTimeMillis()).apply()
                Uri.parse(location)
            } finally { conn.disconnect() }
        }
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, google)
    }

    /** True while a sign-in the app started is waiting for Google's answer. */
    fun waiting(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString(KEY_PENDING, null) != null && System.currentTimeMillis() - p.getLong(KEY_AT, 0) < MAX_AGE_MS
    }

    /** Step 3: Google's answer ([callback]) handed to the site with the app's cookie: the new session. */
    suspend fun finish(context: Context, callback: Uri): String = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pending = prefs.getString(KEY_PENDING, null)?.takeIf { waiting(context) }
            ?: throw IOException("That sign-in took too long. Start again.")
        prefs.edit().remove(KEY_PENDING).remove(KEY_AT).apply()
        if (callback.getQueryParameter("error") != null) throw IOException("Google sign-in was cancelled.")
        val conn = open("/auth/google/callback?" + (callback.encodedQuery ?: ""), "$PENDING=$pending")
        try {
            conn.responseCode
            cookie(conn, Api.COOKIE) ?: throw IOException(errorText(conn.getHeaderField("Location") ?: ""))
        } finally { conn.disconnect() }
    }

    /** The site's sign-in errors (login.html?error=…), in words. */
    private fun errorText(location: String): String = when (Uri.parse(location).getQueryParameter("error")) {
        "domain" -> "That Google account isn't one MHS Today accepts. Use your school Google account."
        "denied" -> "Google sign-in was cancelled."
        "state" -> "That sign-in expired. Start again."
        "busy" -> "Too many people are signing in right now. Wait a minute and try again."
        "config" -> "Sign-in isn't set up on mhstoday.com right now."
        "paused" -> "Sign-in is paused on mhstoday.com right now. Try again later."
        "locked" -> "Sign-in is turned off on mhstoday.com right now."
        else -> "Google sign-in didn't work. Try again."
    }

    private fun open(path: String, cookie: String?): HttpURLConnection =
        (URL(Api.BASE + path).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 20_000
            useCaches = false
            setRequestProperty("User-Agent", Api.userAgent)
            if (cookie != null) setRequestProperty("Cookie", cookie)
        }

    private fun cookie(conn: HttpURLConnection, name: String): String? =
        conn.headerFields.entries.filter { it.key?.equals("Set-Cookie", ignoreCase = true) == true }.flatMap { it.value }
            .map { it.substringBefore(';').trim() }
            .firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.takeIf { it.isNotEmpty() }

    /** A sign-in link the app didn't ask for (someone signing in on the site in Chrome): back to the browser. */
    fun toBrowser(context: Context, link: Uri) {
        val browser = context.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.takeIf { it != context.packageName && it != "android" }
        val intent = Intent(Intent.ACTION_VIEW, link).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (browser != null) intent.setPackage(browser)
        try { context.startActivity(intent) } catch (_: Exception) { context.startActivity(Intent(Intent.ACTION_VIEW, link).setPackage("com.android.chrome").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
