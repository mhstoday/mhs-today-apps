package app.mhstoday.phone.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mhstoday.common.Repo
import app.mhstoday.phone.ui.MhsTheme
import app.mhstoday.phone.ui.WidgetOptionsScreen

/**
 * The widget's options, from the home screen: long-press the widget and pick its settings (or the pencil).
 * Every change is saved and drawn as it's made, so Back and Done both keep it.
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val id = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // OK from the start: the widget is added (or kept) however this screen is left
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val repo = Repo.get(this)
        setContent {
            val snap by repo.state.collectAsStateWithLifecycle()
            MhsTheme(snap.options) {
                WidgetOptionsScreen(snap, repo, onBack = { finish() }, backLabel = "Done")
            }
        }
    }

    override fun onStop() {
        super.onStop()
        SimpleWidget.updateAll(this)
    }
}
