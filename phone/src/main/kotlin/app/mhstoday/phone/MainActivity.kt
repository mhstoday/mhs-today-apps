package app.mhstoday.phone

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mhstoday.common.Repo
import app.mhstoday.phone.ui.AccountScreen
import app.mhstoday.phone.ui.MhsTheme
import app.mhstoday.phone.ui.OptionsScreen
import app.mhstoday.phone.ui.SimpleScreen
import app.mhstoday.phone.ui.WidgetOptionsScreen
import kotlinx.coroutines.launch

/** Simple mode, its Options, the widget's options and the account: four screens, Back goes home. */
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
            val snap by repo.state.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            var screen by rememberSaveable { mutableStateOf(SIMPLE) }
            requested.value?.let { screen = it; requested.value = null }
            // fresh data each time the app comes back (the saved copy shows meanwhile, or offline)
            LifecycleEventEffect(Lifecycle.Event.ON_START) { scope.launch { repo.sync() } }
            // "Keep screen on", while Simple mode is showing (the site does this on classroom screens)
            val keepOn = snap.options.keepAwake && screen == SIMPLE
            DisposableEffect(keepOn) {
                if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            BackHandler(enabled = screen != SIMPLE) { screen = if (screen == WIDGET) OPTIONS else SIMPLE }
            MhsTheme(snap.options) {
                when (screen) {
                    OPTIONS -> OptionsScreen(snap, repo, onWidgetOptions = { screen = WIDGET }, onBack = { screen = SIMPLE })
                    WIDGET -> WidgetOptionsScreen(snap, repo, onBack = { screen = OPTIONS })
                    ACCOUNT -> AccountScreen(snap, repo, onBack = { screen = SIMPLE })
                    else -> SimpleScreen(snap, onOptions = { screen = OPTIONS }, onAccount = { screen = ACCOUNT })
                }
            }
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val SIMPLE = "simple"
        const val OPTIONS = "options"
        const val WIDGET = "widget-options"
        const val ACCOUNT = "account"
    }
}
