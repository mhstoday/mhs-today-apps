package app.mhstoday.watch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import app.mhstoday.watch.data.Repo
import app.mhstoday.watch.ui.AccountScreen
import app.mhstoday.watch.ui.OptionsScreen
import app.mhstoday.watch.ui.SimpleScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = Repo.get(this)
        setContent {
            val snap by repo.state.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            // fresh data each time the app comes back on screen (the saved copy shows meanwhile, or offline)
            LifecycleEventEffect(Lifecycle.Event.ON_START) {
                scope.launch { repo.sync(); SimpleTileService.refresh(this@MainActivity) }
            }
            MaterialTheme {
                AppScaffold {
                    val nav = rememberSwipeDismissableNavController()
                    SwipeDismissableNavHost(navController = nav, startDestination = "simple") {
                        composable("simple") {
                            SimpleScreen(snap, onOptions = { nav.navigate("options") }, onAccount = { nav.navigate("account") })
                        }
                        composable("options") {
                            OptionsScreen(snap.options) { repo.setOptions(it); SimpleTileService.refresh(this@MainActivity) }
                        }
                        composable("account") { AccountScreen(snap, repo) }
                    }
                }
            }
        }
    }
}
