package app.mhstoday.phone.ui.site

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** A text box that keeps to [max] characters. */
@Composable
fun TextInput(label: String, value: String, onChange: (String) -> Unit, max: Int = 120, lines: Int = 1, number: Boolean = false, modifier: Modifier = Modifier.fillMaxWidth()) =
    OutlinedTextField(
        value = value, onValueChange = { onChange(it.take(max)) }, label = { Text(label) },
        singleLine = lines == 1, minLines = lines, modifier = modifier,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
    )

/** A box that opens a date picker; [value] "yyyy-mm-dd" or "" (none, when [optional]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, onChange: (String) -> Unit, optional: Boolean = false, modifier: Modifier = Modifier.fillMaxWidth()) {
    var open by remember { mutableStateOf(false) }
    PickerBox(label, if (value.isEmpty()) (if (optional) "No date" else "Pick a date") else Fmt.shortDay(value) + " " + (Fmt.date(value)?.year ?: ""), modifier) { open = true }
    if (open) {
        val state = rememberDatePickerState(Fmt.date(value)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = {
                Row {
                    if (optional) TextButton(onClick = { onChange(""); open = false }) { Text("No date") }
                    TextButton(onClick = { open = false }) { Text("Cancel") }
                }
            },
        ) { DatePicker(state) }
    }
}

/** A box that opens a time picker; [value] "hh:mm" or "" (none). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth()) {
    var open by remember { mutableStateOf(false) }
    PickerBox(label, if (value.isEmpty()) "No time" else Fmt.time(value), modifier) { open = true }
    if (open) {
        val (h, m) = value.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 15) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val state = rememberTimePickerState(h, m, false)
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { onChange("%02d:%02d".format(state.hour, state.minute)); open = false }) { Text("OK") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { onChange(""); open = false }) { Text("No time") }
                    TextButton(onClick = { open = false }) { Text("Cancel") }
                }
            },
            text = { TimePicker(state) },
        )
    }
}

/** A box that opens a list of [options] (value to label). */
@Composable
fun SelectField(label: String, value: String, options: List<Pair<String, String>>, onChange: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth()) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        PickerBox(label, options.firstOrNull { it.first == value }?.second ?: "Choose", Modifier.fillMaxWidth()) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((v, text) in options) DropdownMenuItem(text = { Text(text) }, onClick = { onChange(v); open = false })
        }
    }
}

@Composable
private fun PickerBox(label: String, text: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier) {
        OutlinedTextField(value = text, onValueChange = {}, readOnly = true, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        // the whole box opens the picker (a read-only text field would otherwise take the tap)
        Box(Modifier.matchParentSize().clickable(onClick = onClick))
    }
}

@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, fontSize = 15.sp, color = site.text)
    }

/** A form in a dialog: [save] runs on Save, and the dialog closes when it's done. */
@Composable
fun FormDialog(title: String, saveText: String = "Save changes", busy: Boolean, onDismiss: () -> Unit, onSave: () -> Unit, content: @Composable () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp)) { content() } },
        confirmButton = { TextButton(onClick = onSave, enabled = !busy) { Text(saveText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

/** "Delete …?" */
@Composable
fun ConfirmDialog(text: String, yes: String = "Delete", onDismiss: () -> Unit, onYes: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onYes(); onDismiss() }) { Text(yes, color = site.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

fun todayIso(): String = LocalDate.now().toString()
