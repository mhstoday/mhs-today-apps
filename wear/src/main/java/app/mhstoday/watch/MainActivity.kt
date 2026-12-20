package app.mhstoday.watch

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import app.mhstoday.common.Repo
import app.mhstoday.watch.ui.AccountScreen
import app.mhstoday.watch.ui.OptionsScreen
import app.mhstoday.watch.ui.SimpleScreen
import app.mhstoday.watch.ui.TileOptionsScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    // the screen to open (the tile's Options button), from the starting intent or a later one
    private val requested = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requested.value = intent.getStringExtra(EXTRA_SCREEN)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requested.value = intent?.getStringExtra(EXTRA_SCREEN)
        val repo = Repo.get(this)
        setContent {
            val snap by repo.state.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            // fresh data each time the app comes back on screen (the saved copy shows meanwhile, or offline)
            LifecycleEventEffect(Lifecycle.Event.ON_START) {
                scope.launch { repo.sync(); SimpleTileService.refresh(this@MainActivity) }
            }
            // the optional class timer needs the notification permission on Android 13+: ask when it is turned on,
            // and turn it back off if it was refused
            val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (!granted) repo.setOptions(repo.state.value.options.copy(liveTimer = false))
                else app.mhstoday.common.ClassTimer.update(this@MainActivity)
            }
            LaunchedEffect(snap.options.liveTimer) {
                if (snap.options.liveTimer && app.mhstoday.common.ClassTimer.needsPermission(this@MainActivity))
                    askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            MaterialTheme {
                AppScaffold {
                    val nav = rememberSwipeDismissableNavController()
                    val screen by requested
                    LaunchedEffect(screen) {
                        if (screen == SCREEN_TILE_OPTIONS) {
                            nav.navigate("tile-options") { popUpTo("simple") }
                            requested.value = null
                        }
                    }
                    SwipeDismissableNavHost(navController = nav, startDestination = "simple") {
                        composable("simple") {
                            SimpleScreen(snap, onOptions = { nav.navigate("options") }, onAccount = { nav.navigate("account") })
                        }
                        composable("options") {
                            OptionsScreen(
                                snap.options, snap.widgetFollowsApp,
                                onChange = { repo.setOptions(it); SimpleTileService.refresh(this@MainActivity) },
                                onTileOptions = { nav.navigate("tile-options") },
                            )
                        }
                        composable("tile-options") {
                            TileOptionsScreen(
                                snap.ownWidgetOptions, snap.widgetFollowsApp,
                                onFollow = { repo.setWidgetFollowsApp(it); SimpleTileService.refresh(this@MainActivity) },
                                onChange = { repo.setWidgetOptions(it); SimpleTileService.refresh(this@MainActivity) },
                            )
                        }
                        composable("account") { AccountScreen(snap, repo) }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val SCREEN_TILE_OPTIONS = "tile-options"
    }
}
