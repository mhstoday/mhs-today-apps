package app.mhstoday.phone.ui.site

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Repo
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.User
import app.mhstoday.shared.Bell
import app.mhstoday.shared.Classes
import app.mhstoday.shared.IcImport
import app.mhstoday.shared.SchoolClass
import app.mhstoday.shared.SimpleMode
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class ClassesData(val me: User?, val classes: Map<String, SchoolClass>)
private data class Row4(val name: String = "", val teacher: String = "", val room: String = "", val lunch: String = "")

/** My classes (schedule.js): one row per color block plus Advisory, and where each block lands on Days A–D. */
@Composable
fun ClassesScreen(snap: Snapshot, go: (String) -> Unit, header: (LazyListScope.() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loader = rememberLoader(snap.signedIn) {
        ClassesData(User.from(obj("/api/me").optJSONObject("user")), Bell.classesFromJson(obj("/api/classes")))
    }
    val actions = rememberActions()
    val rows = remember { mutableStateMapOf<String, Row4>() }
    var dirty by rememberSaveable { mutableStateOf(false) }
    var filled by remember { mutableStateOf(false) }
    val d = loader.value
    LaunchedEffect(d) {
        if (d != null && !dirty) {
            rows.clear()
            for ((k, c) in d.classes) rows[k] = Row4(c.name, c.teacher, c.room, c.lunch ?: "")
            filled = true
        }
    }
    val todayLetter = snap.calendar?.let { it.dayInfo(SimpleMode.schoolNow(it.tz, snap.offsetMs).date).dayLetter }
    val keys = Classes.BLOCKS.map { it.key } + Bell.ADVISORY
    Page(loader, onSignIn = { go("account") }) {
        header?.invoke(this) // shown inside Profile: its name and section chips on top
        if (d == null || !filled) return@Page
        val teacher = d.me?.teacher == true
        item {
            PageTitle(if (header == null) "My classes" else "", if (teacher) "Type each class you teach next to the color block it meets in; the day letter decides which hour that is. Leave prep periods blank."
                else "Each class belongs to a color block. Enter each class once, and the day letter decides which hour it meets in.")
        }
        if (!teacher) item { ImportCard(startOpen = d.classes.isEmpty()) { found ->
            for ((k, c) in found) rows[k] = Row4(c.name, c.teacher, c.room, c.lunch ?: "")
            dirty = true
            actions.toast("Filled in. Check your classes, then press Save.")
        } }
        item {
            SiteCard(title = "Classes") {
                for (b in Classes.BLOCKS) {
                    val r = rows[b.key] ?: Row4()
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(b.label, color = Color(b.ink), fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                modifier = Modifier.background(Color(b.color), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 2.dp))
                            HGap(8.dp)
                            Muted(Classes.meetings(b.key).joinToString(" · ") { "${it.letter}${it.hour}" }, size = 12.sp)
                        }
                        TextInput(if (teacher) "Class you teach" else "Class name", r.name, { rows[b.key] = r.copy(name = it); dirty = true }, max = 60)
                        if (!teacher) Row {
                            TextInput("Teacher", r.teacher, { rows[b.key] = r.copy(teacher = it); dirty = true }, max = 60, modifier = Modifier.weight(1.4f)); HGap()
                            TextInput("Room", r.room, { rows[b.key] = r.copy(room = it); dirty = true }, max = 20, modifier = Modifier.weight(1f))
                        }
                        if (b.key in Classes.LUNCH_BLOCKS) SelectField("Lunch", r.lunch, listOf("" to "Lunch?") + Bell.LUNCH_NAMES.map { it to "$it Lunch" }, { rows[b.key] = r.copy(lunch = it); dirty = true })
                    }
                    Divider()
                }
                val a = rows[Bell.ADVISORY] ?: Row4()
                Strong("Advisory", size = 15.sp)
                TextInput("Advisory (optional name)", a.name, { rows[Bell.ADVISORY] = a.copy(name = it); dirty = true }, max = 60)
                if (!teacher) Row {
                    TextInput("Teacher", a.teacher, { rows[Bell.ADVISORY] = a.copy(teacher = it); dirty = true }, max = 60, modifier = Modifier.weight(1.4f)); HGap()
                    TextInput("Room", a.room, { rows[Bell.ADVISORY] = a.copy(room = it); dirty = true }, max = 20, modifier = Modifier.weight(1f))
                }
                Gap(6.dp)
                val lunchBlocks = Classes.LUNCH_BLOCKS.joinToString(" and ") { k -> "${Classes.blockInfo(k)?.label} (" + Classes.meetings(k).filter { it.hour == Bell.LUNCH_HOUR }.joinToString(", ") { "Day ${it.letter}" } + ")" }
                Muted("Lunch is part of Hour ${Bell.LUNCH_HOUR}, so set it on the class you have then: $lunchBlocks.", size = 13.sp)
                Gap(6.dp)
                ButtonRow {
                    SmallButton(if (dirty) "Save schedule" else "Saved", enabled = dirty && !actions.busy) {
                        actions.run("Schedule saved") {
                            val out = JSONObject()
                            for (k in keys) {
                                val r = rows[k] ?: continue
                                if (r.name.isBlank() && !(k == Bell.ADVISORY && (r.teacher.isNotBlank() || r.room.isNotBlank()))) continue
                                val o = JSONObject().put("name", r.name)
                                if (!teacher) o.put("teacher", r.teacher).put("room", r.room)
                                if (k in Classes.LUNCH_BLOCKS) o.put("lunch", r.lunch)
                                out.put(k, o)
                            }
                            val saved = send("PUT", "/api/classes", out) as? JSONObject ?: JSONObject()
                            Repo.get(context).classesSaved(saved) // Simple mode and the widget follow at once
                            scope.launch {
                                rows.clear()
                                for ((k, c) in Bell.classesFromJson(saved)) rows[k] = Row4(c.name, c.teacher, c.room, c.lunch ?: "")
                                dirty = false
                            }
                        }
                    }
                    var clear by remember { mutableStateOf(false) }
                    SecondaryButton("Clear all") { clear = true }
                    if (clear) ConfirmDialog("Clear every class? (Nothing is saved until you press Save.)", "Clear", { clear = false }) { rows.clear(); dirty = true }
                }
                if (dirty) Text("Unsaved changes", color = site.warnText, fontSize = 13.sp)
            }
        }
        item {
            SiteCard(title = "Rotation") {
                Row(Modifier.fillMaxWidth()) {
                    Muted("Hour", Modifier.width(58.dp), size = 12.sp)
                    for (letter in Bell.ROTATION.keys) Text("Day $letter", Modifier.weight(1f), fontSize = 12.sp,
                        fontWeight = if (letter == todayLetter) FontWeight.Bold else FontWeight.Normal, color = if (letter == todayLetter) site.primary else site.muted)
                }
                for (hour in 1..6) Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                    Column(Modifier.width(58.dp)) {
                        Small("Hour $hour")
                        Bell(snap.calendar).periods("daily").firstOrNull { it.hour == hour }?.let { Muted(Fmt.time(it.start), size = 11.sp) }
                    }
                    for (letter in Bell.ROTATION.keys) {
                        val b = Classes.blockInfo(Bell.ROTATION.getValue(letter)[hour - 1])!!
                        val r = rows[b.key] ?: Row4()
                        Column(Modifier.weight(1f).padding(1.dp).background(Color(b.color), RoundedCornerShape(4.dp)).padding(3.dp)) {
                            Text(r.name.trim().ifEmpty { b.label }, color = Color(b.ink), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                            if (hour == Bell.LUNCH_HOUR && r.lunch.isNotEmpty()) Text("${r.lunch} Lunch", color = Color(b.ink), fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

/** Fill in from Infinite Campus: paste the Schedule page, check what was found, then use it. */
@Composable
private fun ImportCard(startOpen: Boolean, use: (Map<String, SchoolClass>) -> Unit) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    var text by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<IcImport.Result?>(null) }
    SiteCard(title = "Fill in from Infinite Campus", aside = { LinkButton(if (open) "Close" else "Open") { open = !open } }) {
        if (!open) return@SiteCard
        Muted("In Infinite Campus (Campus Student), open Schedule, select the whole page and copy it. Paste it here. It's read on your phone; nothing is sent until you save.", size = 13.sp)
        TextInput("Schedule copied from Infinite Campus", text, { text = it; found = null }, max = 20_000, lines = 4)
        SecondaryButton("Read my schedule", enabled = text.isNotBlank()) { found = IcImport.parse(text) }
        val r = found
        if (r != null) {
            if (r.classes.isEmpty()) Notice("Couldn't find any classes. Copy the whole Schedule page (it has lines like \"Period Yellow\") and try again.", error = true)
            else {
                Small("Found ${r.classes.size} class${if (r.classes.size == 1) "" else "es"}:")
                for ((k, c) in r.classes) Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(Classes.blockInfo(k)?.color); HGap()
                    Small(c.name + listOfNotNull(c.teacher.ifEmpty { null }, c.room.ifEmpty { null }?.let { "Rm $it" }, c.lunch?.let { "$it Lunch" }).joinToString("") { " · $it" })
                }
                for (w in r.warnings) Notice(w)
                Muted("Classes you already entered for other colors are kept. Check everything, then press Save.", size = 13.sp)
                SmallButton("Fill in these classes") { use(r.classes); open = false; text = ""; found = null }
            }
        }
    }
}
