package app.mhstoday.phone.ui.web

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.mhstoday.common.Repo
import app.mhstoday.phone.data.Demo
import app.mhstoday.shared.Api
import app.mhstoday.phone.ui.site.SiteTheme
import app.mhstoday.phone.ui.site.site

/**
 * A web page shown inside the app (school links, group links, the lunch menu's source, pages of mhstoday.com),
 * so nothing in the app sends you out to the browser. Pages on mhstoday.com get the app's session, so you're
 * signed in there too. Links stay in here; only mail, phone and calendar links go to the app made for them.
 */
class WebPageActivity : ComponentActivity() {
    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val start = intent?.dataString?.takeIf { isWeb(it) } ?: run { finish(); return }
        shareSession(this)
        setContent {
            SiteTheme {
                val c = site
                var title by remember { mutableStateOf(Uri.parse(start).host?.removePrefix("www.") ?: "") }
                var host by remember { mutableStateOf(Uri.parse(start).host?.removePrefix("www.") ?: "") }
                var progress by remember { mutableIntStateOf(0) }
                var canGoBack by remember { mutableStateOf(false) }
                BackHandler(enabled = canGoBack) { web?.goBack() }
                Column(Modifier.fillMaxSize().background(c.bg)) {
                    Row(
                        Modifier.fillMaxWidth().background(c.nav).statusBarsPadding().height(52.dp).padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("✕", color = Color.White, fontSize = 20.sp, modifier = Modifier.clickable { finish() }.padding(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title.ifEmpty { host }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (host.isNotEmpty() && title != host) Text(host, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (canGoBack) Text("‹ Back", color = Color.White, fontSize = 15.sp, modifier = Modifier.clickable { web?.goBack() }.padding(10.dp))
                    }
                    if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp), color = c.gold, trackColor = c.nav)
                    AndroidView(
                        modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                settings.setSupportMultipleWindows(false) // target=_blank links open right here
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                        val url = request.url.toString()
                                        if (isWeb(url)) return false // stays in here
                                        handOff(request.url)
                                        return true
                                    }
                                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                        host = url?.let { Uri.parse(it).host?.removePrefix("www.") } ?: host
                                    }
                                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                                        canGoBack = view.canGoBack()
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
                                    override fun onReceivedTitle(view: WebView, t: String?) { title = t?.trim().orEmpty() }
                                }
                                setDownloadListener { _, _, _, _, _ ->
                                    Toast.makeText(ctx, "Files can't be downloaded here.", Toast.LENGTH_SHORT).show()
                                }
                                if (savedInstanceState != null) restoreState(savedInstanceState) else loadUrl(start)
                                web = this
                            }
                        },
                    )
                }
            }
        }
    }

    /** Mail, phone and calendar links go to the app made for them (never a browser); anything else is ignored. */
    private fun handOff(uri: Uri) {
        if (uri.scheme !in setOf("mailto", "tel", "sms", "webcal")) return
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No app here can open that link.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web?.saveState(outState)
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }

    companion object {
        private fun isWeb(url: String) = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

        /** Opens [url] (http or https) inside the app. Returns false when it isn't a web link. */
        /** The built-in page for a page of mhstoday.com, so the site's own links open the app's page, not a web view. */
        private val SITE_PAGES = mapOf(
            "/" to "today", "/index.html" to "today", "/classwork.html" to "assignments", "/events.html" to "events",
            "/calendar.html" to "calendar", "/lunch.html" to "lunch", "/friends.html" to "friends", "/groups.html" to "groups",
            "/links.html" to "links", "/profile.html" to "profile", "/schedule.html" to "classes", "/feedback.html" to "feedback",
        )

        fun open(context: Context, url: String): Boolean {
            if (!isWeb(url.trim())) return false
            val u = Uri.parse(url.trim())
            if (u.host?.removePrefix("www.") == "mhstoday.com") SITE_PAGES[u.path?.ifEmpty { "/" } ?: "/"]?.let { screen ->
                context.startActivity(Intent(context, app.mhstoday.phone.MainActivity::class.java)
                    .putExtra(app.mhstoday.phone.MainActivity.EXTRA_SCREEN, screen)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            }
            val i = Intent(context, WebPageActivity::class.java).setData(Uri.parse(url.trim()))
            if (context !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
            return true
        }

        /** A page of mhstoday.com ("/schedule.html"), inside the app and signed in. */
        fun openSite(context: Context, path: String) = open(context, Api.BASE + path)

        /** The app's session as the site's cookie, so mhstoday.com pages here are signed in (and signed out after). */
        private fun shareSession(context: Context) {
            val cookies = CookieManager.getInstance()
            val token = if (Demo.on) null else Repo.get(context).session
            val cookie = if (token != null) "${Api.COOKIE}=$token; Path=/; Secure; HttpOnly; SameSite=Lax"
            else "${Api.COOKIE}=; Path=/; Secure; HttpOnly; Max-Age=0"
            cookies.setCookie(Api.BASE, cookie)
            cookies.flush()
        }
    }
}
