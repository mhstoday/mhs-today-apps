package app.mhstoday.phone.ui.site

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.Event
import app.mhstoday.phone.data.Friend
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import app.mhstoday.phone.data.str
import app.mhstoday.shared.SimpleMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

private data class LedGroup(val id: String, val name: String, val approved: Boolean)
private data class EventsData(val me: User?, val events: List<Event>, val led: List<LedGroup>, val friends: List<Friend>)

private val WEEKDAY_SHORT = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

/** Events (events.js): everything you can see, a kind filter, and a form to add one. */
@Composable
fun EventsScreen(snap: Snapshot, go: (String) -> Unit) {
    val cal = snap.calendar
    val today = cal?.let { SimpleMode.schoolNow(it.tz, snap.offsetMs).date.toString() } ?: todayIso()
    val loader = rememberLoader(snap.signedIn) {
        coroutineScope {
            val me = async { User.from(obj("/api/me").optJSONObject("user")) }
            val events = async { arr("/api/events").objects().map(Event::from) }
            val groups = async {
                maybe { arr("/api/groups").objects().filter { it.optString("myRole") in listOf("leader", "advisor") }
                    .map { LedGroup(it.optString("id"), it.optString("name"), it.optBoolean("approved")) } } ?: emptyList()
            }
            val friends = async { maybe { obj("/api/friends").optJSONArray("friends")?.objects()?.map(Friend::from) } ?: emptyList() }
            EventsData(me.await(), events.await(), groups.await(), friends.await())
        }
    }
    val actions = rememberActions()
    val reload = { loader.reload() }
    var kind by rememberSaveable { mutableStateOf("") }
    val d = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        item { PageTitle("Events") }
        if (d.me != null) item { AddEventCard(d, today, actions, reload) }
        item {
            FlowRow(Modifier.padding(horizontal = 2.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = kind.isEmpty(), onClick = { kind = "" }, label = { Text("All") })
                for ((k, label) in EVENT_CATEGORIES) FilterChip(selected = kind == k, onClick = { kind = if (kind == k) "" else k }, label = { Text(label) })
            }
        }
        val shown = if (kind.isEmpty()) d.events else d.events.filter { it.category == kind }
        val upcoming = shown.filter { it.end >= today }
        val past = shown.filter { it.end < today }.reversed()
        item {
            SiteCard(title = "Coming up") {
                if (upcoming.isEmpty()) Muted(if (kind.isNotEmpty()) "No upcoming ${EVENT_CATEGORIES[kind]?.lowercase()} events." else "No upcoming events yet.")
                upcoming.forEachIndexed { i, e -> if (i > 0) Divider(); EventRow(e, today, actions, reload, go) }
            }
        }
        if (past.isNotEmpty()) item {
            var open by rememberSaveable { mutableStateOf(false) }
            SiteCard(title = "Past events", aside = { LinkButton(if (open) "Hide" else "Show (${past.size})") { open = !open } }) {
                if (open) past.forEachIndexed { i, e -> if (i > 0) Divider(); EventRow(e, today, actions, reload, go) }
            }
        }
    }
}

@Composable
fun EventRow(e: Event, today: String, actions: Actions, reload: () -> Unit, go: (String) -> Unit) {
    var edit by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 6.dp)) {
        FlowRow(verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            Strong(e.title, size = 16.sp, modifier = Modifier.padding(end = 6.dp))
            EVENT_CATEGORIES[e.category]?.let { KindBadge(e.category!!, it); HGap(4.dp) }
            if (e.hidden) { Badge("Hidden (reported)", site.danger, site.card); HGap(4.dp) }
            when (e.visibility) { "group" -> Badge("Group members", site.border, site.text); "private" -> Badge("Private", site.border, site.text) }
        }
        Muted(listOfNotNull(Fmt.eventWhen(e, today), e.location, e.groupName, e.by?.let { "added by $it" }).joinToString(" · "), size = 13.sp)
        e.description?.let { Small(it) }
        if (e.invitees.isNotEmpty()) Muted("Invited: ${e.invitees.joinToString(", ")}", size = 13.sp)
        e.signup?.let { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted(if (s.limit > 0) "${s.count} of ${s.limit} signed up" else "${s.count} signed up", size = 13.sp); HGap(8.dp)
                if (!e.signedIn) LinkButton("Sign in to sign up") { go("account") }
                else if (s.me) SecondaryButton("Cancel my spot", !actions.busy) {
                    actions.run("Taken off the list", then = reload) { send("POST", "/api/events/${e.id}/signup", JSONObject().put("on", false)) }
                } else {
                    val full = s.limit > 0 && s.count >= s.limit
                    SmallButton(if (full) "Full" else "Sign up", !full && !actions.busy) {
                        actions.run("You're signed up", then = reload) { send("POST", "/api/events/${e.id}/signup", JSONObject().put("on", true)) }
                    }
                }
            }
            if (s.people.isNotEmpty()) Muted(s.people.joinToString(", "), size = 13.sp)
        }
        if (e.mine || (e.signedIn && !e.own)) ButtonRow {
            if (e.signedIn && !e.own) ReportLink("event", e.id, "\"${e.title}\"", actions)
            if (e.mine) LinkButton("Edit") { edit = true }
            if (e.mine) DeleteLink("Delete \"${e.title}\"?", actions, reload) { send("DELETE", "/api/events/${e.id}") }
        }
    }
    if (edit) EditEventDialog(e, actions, onDone = { edit = false; reload() }, onDismiss = { edit = false })
}

@Composable
private fun EditEventDialog(e: Event, actions: Actions, onDone: () -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(e.title) }
    var date by remember { mutableStateOf(e.date) }
    var time by remember { mutableStateOf(e.time ?: "") }
    var until by remember { mutableStateOf(e.repeat?.until ?: "") }
    var endDate by remember { mutableStateOf(e.endDate ?: "") }
    var endTime by remember { mutableStateOf(e.endTime ?: "") }
    var location by remember { mutableStateOf(e.location ?: "") }
    var category by remember { mutableStateOf(e.category ?: "school") }
    var limit by remember { mutableStateOf(e.signup?.limit?.takeIf { it > 0 }?.toString() ?: "") }
    var description by remember { mutableStateOf(e.description ?: "") }
    FormDialog("Edit \"${e.title}\"", busy = actions.busy, onDismiss = onDismiss, onSave = {
        actions.run("Event updated", then = onDone) {
            val body = JSONObject().put("title", title).put("date", date).put("time", time).put("endTime", endTime).put("location", location)
                .put("category", category).put("description", description)
                .put("endDate", if (e.repeat != null) JSONObject.NULL else endDate.ifEmpty { JSONObject.NULL })
                .put("repeat", e.repeat?.let { r -> JSONObject().put("days", JSONArray(r.days)).put("until", until).put("skipNoSchool", r.skipNoSchool) } ?: JSONObject.NULL)
            if (e.signup != null) body.put("signup", JSONObject().put("limit", limit.toIntOrNull() ?: 0))
            send("PUT", "/api/events/${e.id}", body)
        }
    }) {
        TextInput("Title", title, { title = it })
        DateField(if (e.repeat != null) "First day" else "Date", date, { date = it })
        TimeField("Starts (optional)", time, { time = it })
        if (e.repeat != null) DateField("Repeats until", until, { until = it }) else DateField("Ends on (optional, for several days)", endDate, { endDate = it }, optional = true)
        TimeField("Ends (optional)", endTime, { endTime = it })
        TextInput("Where (optional)", location, { location = it })
        SelectField("Kind", category, EVENT_CATEGORIES.toList(), { category = it })
        if (e.signup != null) TextInput("Sign-up limit (empty = no limit)", limit, { limit = it.filter(Char::isDigit) }, max = 3, number = true)
        TextInput("Details (optional)", description, { description = it }, max = 500, lines = 3)
    }
}

@Composable
private fun AddEventCard(d: EventsData, today: String, actions: Actions, reload: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SiteCard(title = "Add an event", aside = { LinkButton(if (open) "Close" else "Open") { open = !open } }) {
        if (!open) return@SiteCard
        val me = d.me!!
        val canPublic = me.canPostEvents || d.led.any { it.approved }
        val options = listOfNotNull(if (canPublic) "public" to "Everyone" else null, if (d.led.isNotEmpty()) "group" to "Members of a group I lead" else null, "private" to "Only friends I invite")
        var visibility by rememberSaveable { mutableStateOf(options.first().first) }
        var group by rememberSaveable { mutableStateOf(if (visibility == "public" && me.canPostEvents) "" else d.led.firstOrNull()?.id ?: "") }
        var title by rememberSaveable { mutableStateOf("") }
        var date by rememberSaveable { mutableStateOf(today) }
        var time by rememberSaveable { mutableStateOf("") }
        var endDate by rememberSaveable { mutableStateOf("") }
        var endTime by rememberSaveable { mutableStateOf("") }
        var location by rememberSaveable { mutableStateOf("") }
        var category by rememberSaveable { mutableStateOf("school") }
        var description by rememberSaveable { mutableStateOf("") }
        var signup by rememberSaveable { mutableStateOf(false) }
        var limit by rememberSaveable { mutableStateOf("") }
        var repeat by rememberSaveable { mutableStateOf(false) }
        val days = remember { mutableStateListOf<Int>() }
        var until by rememberSaveable { mutableStateOf("") }
        var skip by rememberSaveable { mutableStateOf(true) }
        val invite = remember { mutableStateListOf<String>() }

        if (!me.canPostEvents) Muted(
            if (d.led.any { it.approved }) "You can post events for everyone for the groups you lead. Other events for everyone come from admins and verified people."
            else "Events for everyone are posted by admins, verified people and leaders of approved groups. You can still make private events for your friends.", size = 13.sp,
        )
        SelectField("Who can see it", visibility, options, { visibility = it; if (it == "group" && group.isEmpty()) group = d.led.firstOrNull()?.id ?: "" })
        if (visibility != "private" && d.led.isNotEmpty()) {
            val groupOptions = (if (visibility == "public" && me.canPostEvents) listOf("" to "No group") else emptyList()) +
                d.led.map { it.id to it.name + if (it.approved) "" else " (waiting for approval)" }
            SelectField("Group", group, groupOptions, { group = it })
        }
        TextInput("Title", title, { title = it })
        Row { DateField("Date", date, { date = it }, modifier = Modifier.weight(1f)); HGap(); TimeField("Starts", time, { time = it }, Modifier.weight(1f)) }
        Row { DateField("Ends on", endDate, { endDate = it }, optional = true, modifier = Modifier.weight(1f)); HGap(); TimeField("Ends", endTime, { endTime = it }, Modifier.weight(1f)) }
        TextInput("Where (optional)", location, { location = it })
        if (visibility == "private" || group.isEmpty()) SelectField("Kind", category, EVENT_CATEGORIES.toList(), { category = it })
        TextInput("Details (optional)", description, { description = it }, max = 500, lines = 2)
        CheckRow("Repeats every week (meetings, practices)", repeat) { on ->
            repeat = on
            if (on && days.isEmpty()) Fmt.date(date)?.let { days.add(it.dayOfWeek.value % 7) }
            if (on && until.isEmpty()) until = Fmt.addDays(date, 56)
        }
        if (repeat) {
            FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                for (wd in listOf(1, 2, 3, 4, 5, 6, 0)) FilterChip(selected = wd in days, onClick = { if (wd in days) days.remove(wd) else days.add(wd) }, label = { Text(WEEKDAY_SHORT[wd]) })
            }
            DateField("Until", until, { until = it })
            CheckRow("Skip days with no school", skip) { skip = it }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { Switch(checked = signup, onCheckedChange = { signup = it }); HGap(); Small("Sign-up list") }
        if (signup) TextInput("Sign-up limit (empty = no limit)", limit, { limit = it.filter(Char::isDigit) }, max = 3, number = true)
        if (visibility == "private") {
            Strong("Invite", size = 15.sp)
            if (d.friends.isEmpty()) Muted("Add friends to invite them.", size = 13.sp)
            for (f in d.friends) CheckRow(f.name, f.id in invite) { if (it) invite.add(f.id) else invite.remove(f.id) }
        }
        SmallButton("Add event", enabled = title.isNotBlank() && date.isNotEmpty() && !actions.busy) {
            actions.run("Event added", then = { title = ""; description = ""; location = ""; open = false; reload() }) {
                val body = JSONObject().put("title", title).put("date", date).put("time", time).put("description", description).put("visibility", visibility)
                    .put("endDate", endDate.ifEmpty { JSONObject.NULL }).put("endTime", endTime).put("location", location)
                    .put("repeat", if (repeat) JSONObject().put("days", JSONArray(days.toList())).put("until", until).put("skipNoSchool", skip) else JSONObject.NULL)
                    .put("groupId", if (visibility == "private") JSONObject.NULL else group.ifEmpty { JSONObject.NULL })
                    .put("signup", if (signup) JSONObject().put("limit", limit.toIntOrNull() ?: 0) else JSONObject.NULL)
                if (group.isEmpty() || visibility == "private") body.put("category", category)
                if (visibility == "private") body.put("invitees", JSONArray(invite.toList()))
                send("POST", "/api/events", body)
            }
        }
    }
}

@Suppress("unused") private fun JSONObject.idOrNull() = str("id")
