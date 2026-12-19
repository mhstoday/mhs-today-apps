package app.mhstoday.phone.ui.site

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.ClassItem
import app.mhstoday.phone.data.Study
import app.mhstoday.phone.data.Tasks
import app.mhstoday.phone.data.Todo
import app.mhstoday.phone.data.objects
import app.mhstoday.shared.Api
import app.mhstoday.shared.Bell
import app.mhstoday.shared.Classes
import app.mhstoday.shared.SchoolClass
import app.mhstoday.shared.SimpleMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

private data class Classwork(
    val classes: Map<String, SchoolClass>, val todos: List<Todo>, val items: List<ClassItem>, val study: List<Study>, val tasks: Tasks?,
)

/** Assignments (classwork.js): your to-do list, classmates' tests and assignments, study sessions, Google Tasks. */
@Composable
fun AssignmentsScreen(snap: Snapshot, go: (String) -> Unit) {
    val cal = snap.calendar
    val today = cal?.let { SimpleMode.schoolNow(it.tz, snap.offsetMs).date.toString() } ?: todayIso()
    val nextDue = cal?.let { Fmt.nextSchoolDay(it, today) } ?: ""
    val loader = rememberLoader(snap.signedIn) {
        coroutineScope {
            val classes = async { Bell.classesFromJson(obj("/api/classes")) }
            val todos = async { arr("/api/todos").objects().map(Todo::from) }
            val items = async { maybe { arr("/api/classwork").objects().map(ClassItem::from) } ?: emptyList() }
            val study = async { maybe { arr("/api/study").objects().map(Study::from) } ?: emptyList() }
            val tasks = async {
                try { Tasks.from(obj("/api/tasks")) } catch (e: Api.HttpError) {
                    if (e.status == 409) Tasks(true, false, null, emptyList(), emptyList()) else Tasks(true, true, e.message, emptyList(), emptyList())
                } catch (e: app.mhstoday.phone.data.SiteData.NotSignedIn) { throw e } catch (e: Exception) { null }
            }
            Classwork(classes.await(), todos.await(), items.await(), study.await(), tasks.await())
        }
    }
    val actions = rememberActions()
    val reload = { loader.reload() }
    val d = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        val mine = Classes.BLOCKS.filter { d.classes.containsKey(it.key) }
        val classOptions = mine.map { it.key to d.classes.getValue(it.key).name }
        item { PageTitle("Assignments", "Your to-do list, and the tests and assignments your classmates add for your classes.") }
        if (mine.isEmpty()) item { Notice("Add your classes on My classes to see your classmates' tests and assignments.") { LinkButton("My classes") { go("classes") } } }

        // ---- my to-do list
        item {
            val open = d.todos.filter { !it.done }
            val done = d.todos.filter { it.done }
            var showDone by rememberSaveable { mutableStateOf(false) }
            SiteCard(title = "My to-do list", aside = { if (open.isNotEmpty()) Muted("${open.size} to do", size = 13.sp) }) {
                Muted("Only you see this.", size = 13.sp)
                AddTodo(nextDue, classOptions, actions, reload)
                if (open.isEmpty()) Muted(if (done.isNotEmpty()) "All done. Nice!" else "Nothing yet. Add your homework, a form to bring back, anything you need to remember.")
                for (t in open) TodoRow(t, today, classOptions, actions, reload)
                if (done.isNotEmpty()) {
                    LinkButton(if (showDone) "Hide done (${done.size})" else "Done (${done.size})") { showDone = !showDone }
                    if (showDone) for (t in done) TodoRow(t, today, classOptions, actions, reload)
                }
            }
        }

        // ---- Google Tasks
        val tasks = d.tasks
        if (tasks != null && tasks.available) item {
            SiteCard(title = "Google Tasks") {
                when {
                    !tasks.connected -> Muted("Connect Google Tasks on mhstoday.com (Assignments → Connect): Google's sign-in for it only works in a browser. Once connected, your tasks show here.")
                    tasks.error != null -> Notice(tasks.error, error = true)
                    else -> {
                        AddTask(tasks, nextDue, actions, reload)
                        if (tasks.tasks.isEmpty()) Muted("Nothing to do. Nice!")
                        for (t in tasks.tasks) Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = false, enabled = !actions.busy, onCheckedChange = {
                                actions.run("Done!", then = reload) { send("PUT", "/api/tasks/${enc(t.listId)}/${enc(t.id)}", JSONObject().put("done", true)) }
                            })
                            Column(Modifier.weight(1f)) {
                                Strong(t.title, size = 15.sp)
                                val meta = listOfNotNull(t.due?.let { if (it < today) "Overdue · ${Fmt.relativeDay(it, today)}" else Fmt.due(it, today) }, if (tasks.lists.size > 1) t.list else null)
                                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), fontSize = 13.sp, color = if (t.due != null && t.due < today) site.danger else site.muted)
                                t.notes?.let { Small(it) }
                            }
                        }
                        var confirm by remember { mutableStateOf(false) }
                        LinkButton("Disconnect Google Tasks", danger = true) { confirm = true }
                        if (confirm) ConfirmDialog("Disconnect Google Tasks? Your tasks stay in Google; MHS Today just stops showing them.", "Disconnect", { confirm = false }) {
                            actions.run("Google Tasks disconnected", then = reload) { send("DELETE", "/api/tasks/connection") }
                        }
                    }
                }
            }
        }

        // ---- tests & assignments for my classes
        if (mine.isNotEmpty()) item {
            SiteCard(title = "Tests & assignments") {
                Muted("For your classes, added by classmates. Everyone in the class sees them.", size = 13.sp)
                AddClassItem(mine.map { it.key to "${d.classes.getValue(it.key).name} (${it.label})" + if (d.classes.getValue(it.key).teacher.isEmpty()) " – add the teacher first" else "" },
                    mine.filter { d.classes.getValue(it.key).teacher.isNotEmpty() }.map { it.key }, nextDue, actions, reload)
                if (d.items.isEmpty()) Muted("Nothing yet. When you hear about a test or assignment, add it so your class knows.")
                for (i in d.items) ClassItemRow(i, today, d.todos, actions, reload)
            }
        }

        // ---- study sessions
        if (mine.isNotEmpty()) item {
            SiteCard(title = "Study sessions") {
                AddStudy(mine.map { it.key to "${d.classes.getValue(it.key).name} (${it.label})" }, today, actions, reload)
                if (d.study.isEmpty()) Muted("No study sessions planned yet.")
                for (s in d.study) Column(Modifier.padding(vertical = 4.dp)) {
                    val b = Classes.blockInfo(s.block)
                    Row(verticalAlignment = Alignment.CenterVertically) { Strong(s.title, size = 15.sp); if (s.hidden) { HGap(); Badge("Hidden (reported)", site.danger, site.card) } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(b?.color); HGap()
                        Small(s.className + " · " + Fmt.relativeDay(s.date, today) + (s.time?.let { " · ${Fmt.time(it)}" } ?: "") + (s.place?.let { " · $it" } ?: ""))
                    }
                    s.notes?.let { Small(it) }
                    Muted("${s.going} going: ${s.people.joinToString(", ")}", size = 13.sp)
                    ButtonRow {
                        if (s.me) SecondaryButton("Not going", !actions.busy) { actions.run(then = reload) { send("POST", "/api/study/${s.id}/going", JSONObject().put("on", false)) } }
                        else SmallButton("I'm going", !actions.busy) { actions.run(then = reload) { send("POST", "/api/study/${s.id}/going", JSONObject().put("on", true)) } }
                        if (s.canDelete) DeleteLink("Delete \"${s.title}\"?", actions, reload) { send("DELETE", "/api/study/${s.id}") }
                        if (!s.mine) ReportLink("study", s.id, "the study session \"${s.title}\"", actions)
                    }
                }
            }
        }
    }
}

fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

@Composable
private fun AddTodo(nextDue: String, classOptions: List<Pair<String, String>>, actions: Actions, reload: () -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf(nextDue) }
    var block by rememberSaveable { mutableStateOf("") }
    TextInput("Add a to-do", title, { title = it })
    Row(verticalAlignment = Alignment.CenterVertically) {
        DateField("Due", due, { due = it }, optional = true, modifier = Modifier.weight(1f))
        if (classOptions.isNotEmpty()) { HGap(); SelectField("Class", block, listOf("" to "No class") + classOptions, { block = it }, Modifier.weight(1f)) }
    }
    SmallButton("Add", enabled = title.isNotBlank() && !actions.busy) {
        actions.run(then = { title = ""; due = nextDue; reload() }) {
            send("POST", "/api/todos", JSONObject().put("title", title).put("due", due.ifEmpty { JSONObject.NULL }).put("block", block.ifEmpty { JSONObject.NULL }))
        }
    }
}

@Composable
private fun TodoRow(t: Todo, today: String, classOptions: List<Pair<String, String>>, actions: Actions, reload: () -> Unit) {
    var edit by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = t.done, enabled = !actions.busy, onCheckedChange = { on ->
            actions.run(if (on) "Done!" else null, then = reload) { send("PUT", "/api/todos/${t.id}", JSONObject().put("done", on)) }
        })
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 15.sp, color = if (t.done) site.muted else site.text, textDecoration = if (t.done) TextDecoration.LineThrough else null)
            val due = t.due
            val meta = listOfNotNull(due?.let { if (it < today && !t.done) "Overdue · ${Fmt.relativeDay(it, today)}" else Fmt.due(it, today) }, t.className)
            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), fontSize = 13.sp, color = if (due != null && due < today && !t.done) site.danger else site.muted)
            t.notes?.let { Small(it) }
        }
        if (!t.done) LinkButton("Edit") { edit = true }
        DeleteLink(null, actions, reload) { send("DELETE", "/api/todos/${t.id}") }
    }
    if (edit) {
        var title by remember { mutableStateOf(t.title) }
        var due by remember { mutableStateOf(t.due ?: "") }
        var block by remember { mutableStateOf(t.block ?: "") }
        var notes by remember { mutableStateOf(t.notes ?: "") }
        FormDialog("Edit to-do", busy = actions.busy, onDismiss = { edit = false }, onSave = {
            actions.run("Saved", then = { edit = false; reload() }) {
                send("PUT", "/api/todos/${t.id}", JSONObject().put("title", title).put("due", due.ifEmpty { JSONObject.NULL })
                    .put("block", block.ifEmpty { JSONObject.NULL }).put("notes", notes))
            }
        }) {
            TextInput("What", title, { title = it })
            DateField("Due (optional)", due, { due = it }, optional = true)
            SelectField("Class (optional)", block, listOf("" to "No class") + classOptions, { block = it })
            TextInput("Notes (optional)", notes, { notes = it }, max = 300, lines = 3)
        }
    }
}

@Composable
private fun AddTask(tasks: Tasks, nextDue: String, actions: Actions, reload: () -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf(nextDue) }
    var list by rememberSaveable { mutableStateOf(tasks.lists.firstOrNull()?.id ?: "") }
    TextInput("Add to Google Tasks", title, { title = it })
    Row {
        DateField("Due", due, { due = it }, optional = true, modifier = Modifier.weight(1f))
        if (tasks.lists.size > 1) { HGap(); SelectField("List", list, tasks.lists.map { it.id to it.title }, { list = it }, Modifier.weight(1f)) }
    }
    SmallButton("Add", enabled = title.isNotBlank() && !actions.busy) {
        actions.run("Added to Google Tasks", then = { title = ""; due = nextDue; reload() }) {
            send("POST", "/api/tasks", JSONObject().put("title", title).put("due", due.ifEmpty { JSONObject.NULL }).put("notes", "").put("listId", list.ifEmpty { JSONObject.NULL }))
        }
    }
}

@Composable
private fun AddClassItem(options: List<Pair<String, String>>, allowed: List<String>, nextDue: String, actions: Actions, reload: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (!open) { SecondaryButton("+ Add a test or assignment") { open = true }; return }
    var block by rememberSaveable { mutableStateOf(allowed.firstOrNull() ?: "") }
    var kind by rememberSaveable { mutableStateOf("test") }
    var title by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf(nextDue) }
    var notes by rememberSaveable { mutableStateOf("") }
    SelectField("Class", block, options.filter { it.first in allowed }, { block = it })
    if (allowed.size < options.size) Muted("To add things for a class, its teacher must be on My classes.", size = 13.sp)
    Row {
        SelectField("What", kind, KIND_LABEL.toList(), { kind = it }, Modifier.weight(1f)); HGap()
        DateField("Due", due, { due = it }, modifier = Modifier.weight(1f))
    }
    TextInput("Title", title, { title = it }, max = 100)
    TextInput("Notes (optional)", notes, { notes = it }, max = 300)
    ButtonRow {
        SmallButton("Add for the class", enabled = title.isNotBlank() && block.isNotEmpty() && due.isNotEmpty() && !actions.busy) {
            actions.run("Added. Your classmates can see it now.", then = { title = ""; notes = ""; due = nextDue; open = false; reload() }) {
                send("POST", "/api/classwork", JSONObject().put("block", block).put("kind", kind).put("title", title).put("due", due).put("notes", notes))
            }
        }
        LinkButton("Cancel") { open = false }
    }
}

@Composable
private fun ClassItemRow(i: ClassItem, today: String, todos: List<Todo>, actions: Actions, reload: () -> Unit) {
    val b = Classes.blockInfo(i.block)
    val todoTitle = "${KIND_LABEL[i.kind]}: ${i.title}"
    val onList = todos.any { !it.done && it.due == i.due && it.title.equals(todoTitle, ignoreCase = true) }
    var edit by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KindBadge(i.kind, KIND_LABEL[i.kind] ?: i.kind); HGap(); Strong(i.title, size = 15.sp)
            if (i.hidden) { HGap(); Badge("Hidden (reported)", site.danger, site.card) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(b?.color); HGap()
            Text("${i.className} · ${Fmt.due(i.due, today)}", fontSize = 14.sp, color = if (i.due < today) site.muted else site.text)
        }
        i.notes?.let { Small(it) }
        Muted("added by ${i.by}", size = 13.sp)
        ButtonRow {
            if (onList) Muted("On my list ✓", size = 13.sp, modifier = Modifier.padding(6.dp))
            else LinkButton("Add to my list", enabled = !actions.busy) {
                actions.run("Added to your to-do list", then = reload) {
                    send("POST", "/api/todos", JSONObject().put("title", todoTitle).put("due", i.due).put("block", i.block).put("notes", i.notes ?: ""))
                }
            }
            if (i.canDelete) LinkButton("Edit") { edit = true }
            if (i.canDelete) DeleteLink("Delete \"${i.title}\" for everyone in the class?", actions, reload) { send("DELETE", "/api/classwork/${i.id}") }
            if (!i.mine) ReportLink("classwork", i.id, "\"${i.title}\"", actions)
        }
    }
    if (edit) {
        var kind by remember { mutableStateOf(i.kind) }
        var due by remember { mutableStateOf(i.due) }
        var title by remember { mutableStateOf(i.title) }
        var notes by remember { mutableStateOf(i.notes ?: "") }
        FormDialog("Edit \"${i.title}\"", busy = actions.busy, onDismiss = { edit = false }, onSave = {
            actions.run("Updated for everyone in the class", then = { edit = false; reload() }) {
                send("PUT", "/api/classwork/${i.id}", JSONObject().put("kind", kind).put("due", due).put("title", title).put("notes", notes))
            }
        }) {
            SelectField("What", kind, KIND_LABEL.toList(), { kind = it })
            DateField("Due", due, { due = it })
            TextInput("Title", title, { title = it }, max = 100)
            TextInput("Notes (optional)", notes, { notes = it }, max = 300, lines = 3)
        }
    }
}

@Composable
private fun AddStudy(options: List<Pair<String, String>>, today: String, actions: Actions, reload: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (!open) { SecondaryButton("+ Plan a study session") { open = true }; return }
    var block by rememberSaveable { mutableStateOf(options.firstOrNull()?.first ?: "") }
    var title by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today) }
    var time by rememberSaveable { mutableStateOf("") }
    var place by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    SelectField("Class", block, options, { block = it })
    TextInput("What (e.g. Unit 3 review)", title, { title = it }, max = 80)
    Row { DateField("Day", date, { date = it }, modifier = Modifier.weight(1f)); HGap(); TimeField("Time", time, { time = it }, Modifier.weight(1f)) }
    TextInput("Where (optional)", place, { place = it }, max = 80)
    TextInput("Notes (optional)", notes, { notes = it }, max = 300)
    ButtonRow {
        SmallButton("Plan it", enabled = title.isNotBlank() && date.isNotEmpty() && !actions.busy) {
            actions.run("Study session planned. Classmates can see it now.", then = { title = ""; place = ""; notes = ""; open = false; reload() }) {
                send("POST", "/api/study", JSONObject().put("block", block).put("title", title).put("date", date).put("time", time).put("place", place).put("notes", notes))
            }
        }
        LinkButton("Cancel") { open = false }
    }
}

/** A Delete link, asking first when [question] is given. */
@Composable
fun DeleteLink(question: String?, actions: Actions, reload: () -> Unit, block: suspend app.mhstoday.phone.data.SiteData.() -> Unit) {
    var ask by remember { mutableStateOf(false) }
    LinkButton("Delete", danger = true, enabled = !actions.busy) { if (question != null) ask = true else actions.run(then = reload, block = block) }
    if (ask) ConfirmDialog(question!!, onDismiss = { ask = false }) { actions.run(then = reload, block = block) }
}

private val REPORT_REASONS = listOf("mean" to "Mean or bullying", "inappropriate" to "Inappropriate", "spam" to "Spam or nonsense",
    "private" to "Shares someone's private info", "other" to "Something else")

/** Report something someone else posted (admins look at it; they don't say who reported it). */
@Composable
fun ReportLink(kind: String, id: String, what: String, actions: Actions, ref: JSONObject? = null) {
    var open by remember { mutableStateOf(false) }
    LinkButton("Report") { open = true }
    if (!open) return
    var reason by remember { mutableStateOf("mean") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Report this?") },
        text = {
            Column {
                Muted("Admins will look at $what. They won't tell anyone who reported it.", size = 13.sp)
                for ((v, label) in REPORT_REASONS) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = reason == v, onClick = { reason = v }); Text(label, fontSize = 15.sp)
                }
                TextInput("Anything else (optional)", note, { note = it }, max = 300)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                actions.run(then = { open = false }) {
                    val r = send("POST", "/api/reports", JSONObject().put("kind", kind).put("ref", ref ?: JSONObject().put("id", id)).put("reason", reason).put("note", note))
                    val already = (r as? JSONObject)?.optBoolean("already") == true
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        actions.toast(if (already) "You already reported this. Admins will take a look." else "Thanks for telling us. Admins will take a look.")
                    }
                }
            }) { Text("Report", color = site.danger) }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
    )
}

@Suppress("unused") private fun JSONArray.ids() = (0 until length()).map { getString(it) }
