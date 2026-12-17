package app.mhstoday.watch.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import app.mhstoday.watch.data.Options

private val ACCENTS = listOf("gold", "blue", "green", "pink", "plain")
private val THEMES = listOf("black", "dark")

/** The same choices as Options on the site's Simple mode (the ones that fit a watch). */
@Composable
fun OptionsScreen(o: Options, onChange: (Options) -> Unit) {
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) {
        ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text("Show") } }
            item { Toggle("What's next", o.next) { onChange(o.copy(next = it)) } }
            item { Toggle("Today's schedule", o.schedule) { onChange(o.copy(schedule = it)) } }
            item { Toggle("Date & day letter", o.date) { onChange(o.copy(date = it)) } }
            item { Toggle("Seconds on the clock", o.seconds) { onChange(o.copy(seconds = it)) } }
            item { Toggle("24-hour clock", o.h24) { onChange(o.copy(h24 = it)) } }
            item { Toggle("Time left in minutes", o.minutes) { onChange(o.copy(minutes = it)) } }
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
                Text(
                    "The tile uses these too (except the schedule, which doesn't fit).",
                    fontSize = 11.sp, textAlign = TextAlign.Center,
                )
            }
            item {
                Button(
                    onClick = { onChange(Options()) }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(), label = { Text("Reset") },
                )
            }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    SwitchButton(checked = checked, onCheckedChange = onChecked, modifier = Modifier.fillMaxWidth(), label = { Text(label) })
}
