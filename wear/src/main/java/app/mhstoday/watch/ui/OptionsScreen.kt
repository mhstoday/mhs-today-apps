package app.mhstoday.watch.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import app.mhstoday.common.Options

private val ACCENTS = listOf("gold", "blue", "green", "pink", "plain")
private val THEMES = listOf("black", "dark")

/** The app's Simple mode options (the same choices as Options on the site, the ones that fit a watch). */
@Composable
fun OptionsScreen(o: Options, widgetFollowsApp: Boolean, onChange: (Options) -> Unit, onTileOptions: () -> Unit) {
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text("Options") } }
            optionItems(o, withSchedule = true, onChange)
            item {
                Button(
                    onClick = onTileOptions, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    label = { Text("Tile options") },
                    secondaryLabel = { Text(if (widgetFollowsApp) "Same as the app" else "Its own") },
                )
            }
        }
    }
}

/** The tile's options: the app's ("Same as the app", the default), or its own. */
@Composable
fun TileOptionsScreen(own: Options, followsApp: Boolean, onFollow: (Boolean) -> Unit, onChange: (Options) -> Unit) {
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) { contentPadding ->
        ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text("Tile options") } }
            item { Toggle("Same as the app", followsApp, onFollow) }
            if (followsApp) {
                item {
                    Text(
                        "The tile follows the app's Options. Turn this off to choose different ones for the tile.",
                        fontSize = 12.sp, textAlign = TextAlign.Center,
                    )
                }
            } else {
                // the schedule is app-only: a tile can't scroll
                optionItems(own, withSchedule = false, onChange)
            }
        }
    }
}

private fun ScalingLazyListScope.optionItems(o: Options, withSchedule: Boolean, onChange: (Options) -> Unit) {
    item { ListHeader { Text("Show") } }
    item { Toggle("What's next", o.next) { onChange(o.copy(next = it)) } }
    if (withSchedule) item { Toggle("Today's schedule", o.schedule) { onChange(o.copy(schedule = it)) } }
    item { Toggle("Date & day letter", o.date) { onChange(o.copy(date = it)) } }
    item { Toggle("Seconds on the clock", o.seconds) { onChange(o.copy(seconds = it)) } }
    item { Toggle("24-hour clock", o.h24) { onChange(o.copy(h24 = it)) } }
    item { Toggle("Time left in minutes", o.minutes) { onChange(o.copy(minutes = it)) } }
    if (withSchedule) item { Toggle("Class on watch face", o.liveTimer) { onChange(o.copy(liveTimer = it)) } }
    item { ListHeader { Text("Look") } }
    item {
        Button(
            onClick = { onChange(o.copy(accent = ACCENTS[(ACCENTS.indexOf(o.accent) + 1) % ACCENTS.size])) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.filledTonalButtonColors(),
            label = { Text("Color") },
            secondaryLabel = { Text(o.accent.replaceFirstChar { it.uppercase() }, color = accentColor(o.accent)) },
        )
    }
    item {
        Button(
            onClick = { onChange(o.copy(theme = THEMES[(THEMES.indexOf(o.theme) + 1) % THEMES.size])) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.filledTonalButtonColors(),
            label = { Text("Background") },
            secondaryLabel = { Text(if (o.theme == "dark") "Dark blue" else "Black") },
        )
    }
    item {
        Button(
            onClick = { onChange(Options()) }, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(), label = { Text("Reset") },
        )
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    SwitchButton(checked = checked, onCheckedChange = onChecked, modifier = Modifier.fillMaxWidth(), label = { Text(label) })
}
