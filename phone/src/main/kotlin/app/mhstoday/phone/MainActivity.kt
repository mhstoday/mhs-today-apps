package app.mhstoday.phone

import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.platform.LocalContext
import app.mhstoday.phone.data.Demo
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mhstoday.common.Repo
import app.mhstoday.phone.ui.AccountScreen
import app.mhstoday.phone.ui.MhsTheme
import app.mhstoday.phone.ui.OptionsScreen
import app.mhstoday.phone.ui.SimpleScreen
import app.mhstoday.phone.ui.WidgetOptionsScreen
import app.mhstoday.phone.ui.site.AssignmentsScreen
import app.mhstoday.phone.ui.site.CalendarScreen
import app.mhstoday.phone.ui.site.ClassesScreen
import app.mhstoday.phone.ui.site.EventsScreen
import app.mhstoday.phone.ui.site.FeedbackScreen
import app.mhstoday.phone.ui.site.FriendsScreen
import app.mhstoday.phone.ui.site.GroupScreen
import app.mhstoday.phone.ui.site.GroupsScreen
import app.mhstoday.phone.ui.site.LinksScreen
import app.mhstoday.phone.ui.site.LunchScreen
import app.mhstoday.phone.ui.site.AdminScreen
import app.mhstoday.phone.ui.site.ProfileScreen
import app.mhstoday.phone.ui.site.SiteFrame
import app.mhstoday.phone.ui.site.SiteTheme
import app.mhstoday.phone.ui.site.TodayScreen
import app.mhstoday.phone.ui.site.tabsFor
import kotlinx.coroutines.launch

/**
 * MHS Today: the site's pages, built into the app (Today, Assignments, Events, Calendar, Lunch, Profile,
 * My classes), and Simple mode with its options and the widget's. Back goes back a page, then to Today.
 */
class MainActivity : ComponentActivity() {
    private val requested = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requested.value = intent.getStringExtra(EXTRA_SCREEN)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requested.value = intent?.getStringExtra(EXTRA_SCREEN)
        val repo = Repo.get(this)
        setContent {
            val saved by repo.state.collectAsStateWithLifecycle()
            // the preview build: signed in as the sample student
            val context = LocalContext.current
            val snap = if (Demo.on) saved.copy(signedIn = true, userName = Demo.name(context), classes = Demo.classes(context)) else saved
            val scope = rememberCoroutineScope()
            // the pages visited, most recent last: Back goes back through them
            var stack by rememberSaveable { mutableStateOf(listOf(TODAY)) }
            val screen = stack.last()
            fun go(to: String) {
                // (reads the stack now, not `screen` from when this was made: a remembered copy of this
                // function kept the first screen, so tapping Today from another tab did nothing)
                val now = stack
                stack = when {
                    to == now.last() -> now
                    to in TABS || to in MORE_PAGES -> listOf(to) // a tab (or a page from More) starts afresh
                    else -> now + to
                }
            }
            requested.value?.let { go(it); requested.value = null }
            // fresh calendar and classes each time the app comes back (the saved copy shows meanwhile, or offline)
            LifecycleEventEffect(Lifecycle.Event.ON_START) { scope.launch { repo.sync() } }
            // signed out (here or because the session ended): pages for signed-in people go back to Today
            LaunchedEffect(snap.signedIn) { if (!snap.signedIn && screen in SIGNED_IN_ONLY) stack = listOf(TODAY) }

            // the optional class timer needs the notification permission on Android 13+: ask when it is turned on,
            // and turn it back off if it was refused
            val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (!granted) repo.setOptions(repo.state.value.options.copy(liveTimer = false))
                else app.mhstoday.common.ClassTimer.update(this@MainActivity)
            }
            // announcements come as notifications: ask once for the permission (Android 13+), and look for new ones now
            val askOnce = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { }
            LaunchedEffect(Unit) {
                app.mhstoday.phone.notify.Announcements.now(this@MainActivity)
                val prefs = getSharedPreferences("announcements", MODE_PRIVATE)
                if (android.os.Build.VERSION.SDK_INT >= 33 && !Demo.on && !prefs.getBoolean("asked", false) &&
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    prefs.edit().putBoolean("asked", true).apply()
                    askOnce.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            LaunchedEffect(snap.options.liveTimer) {
                if (snap.options.liveTimer && app.mhstoday.common.ClassTimer.needsPermission(this@MainActivity))
                    askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            val keepOn = snap.options.keepAwake && screen == SIMPLE
            DisposableEffect(keepOn) {
                if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            val simpleScreens = screen in setOf(SIMPLE, OPTIONS, WIDGET, ACCOUNT)
            val dark = isSystemInDarkTheme()
            LaunchedEffect(simpleScreens, snap.options.theme, dark) {
                val c = WindowCompat.getInsetsController(window, window.decorView)
                if (simpleScreens) { c.isAppearanceLightStatusBars = snap.options.theme == "light"; c.isAppearanceLightNavigationBars = snap.options.theme == "light" }
                else { c.isAppearanceLightStatusBars = false; c.isAppearanceLightNavigationBars = !dark } // the blue bar on top
            }
            BackHandler(enabled = stack.size > 1 || screen != TODAY) {
                stack = if (stack.size > 1) stack.dropLast(1) else listOf(TODAY)
            }
            val back = { stack = if (stack.size > 1) stack.dropLast(1) else listOf(TODAY) }

            if (simpleScreens) {
                MhsTheme(snap.options) {
                    when (screen) {
                        OPTIONS -> OptionsScreen(snap, repo, onWidgetOptions = { go(WIDGET) }, onBack = back)
                        WIDGET -> WidgetOptionsScreen(snap, repo, onBack = back)
                        ACCOUNT -> AccountScreen(snap, repo, onBack = back)
                        else -> SimpleScreen(snap, onOptions = { go(OPTIONS) }, onAccount = { go(ACCOUNT) }, onHome = { stack = listOf(TODAY) })
                    }
                }
            } else {
                SiteTheme {
                    // the pages from the More sheet light up More
                    val tab = stack.first().let { if (it in TABS) it else if (snap.signedIn) "more" else TODAY }
                    SiteFrame(snap, tab, ::go) {
                        when (screen) {
                            "assignments" -> AssignmentsScreen(snap, ::go)
                            "events" -> EventsScreen(snap, ::go)
                            "calendar" -> CalendarScreen(snap, ::go)
                            "lunch" -> LunchScreen(snap, ::go)
                            "profile" -> ProfileScreen(snap, ::go)
                            "classes" -> ClassesScreen(snap, ::go)
                            "admin" -> AdminScreen(snap, ::go)
                            "friends" -> FriendsScreen(snap, ::go)
                            "groups" -> GroupsScreen(snap, ::go)
                            "links" -> LinksScreen(snap, ::go)
                            "feedback" -> FeedbackScreen(snap, ::go)
                            else -> if (screen.startsWith("group:")) GroupScreen(snap, screen.removePrefix("group:"), ::go, back)
                                else TodayScreen(snap, ::go)
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val TODAY = "today"
        const val SIMPLE = "simple"
        const val OPTIONS = "options"
        const val WIDGET = "widget-options"
        const val ACCOUNT = "account"
        private val TABS = setOf(TODAY, "assignments", "events", "calendar")
        private val MORE_PAGES = setOf("friends", "groups", "lunch", "links", "profile", "classes", "feedback", "admin")
        private val SIGNED_IN_ONLY = setOf("assignments", "events", "calendar", "lunch", "profile", "classes", "friends", "groups", "feedback", "admin")
    }
}
