package app.mhstoday.phone.ui.site

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.CalItem
import app.mhstoday.phone.data.ClassItem
import app.mhstoday.phone.data.Event
import app.mhstoday.phone.data.Friend
import app.mhstoday.phone.data.Lunch
import app.mhstoday.phone.data.Notices
import app.mhstoday.phone.data.Plan
import app.mhstoday.phone.data.Tasks
import app.mhstoday.phone.data.Todo
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import app.mhstoday.shared.Api
import app.mhstoday.shared.Bell
import app.mhstoday.shared.Classes
import app.mhstoday.shared.Current
import app.mhstoday.shared.DayInfo
import app.mhstoday.shared.Period
import app.mhstoday.shared.SchoolCalendar
import app.mhstoday.shared.SchoolClass
import app.mhstoday.shared.SchoolNow
import app.mhstoday.shared.SimpleMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Everything Today shows that comes from the account (the calendar is the app's own saved copy). */
data class TodayData(
    val me: User?,
    val classes: Map<String, SchoolClass>,
    val friends: List<Friend>,
    val events: List<Event>,
    val notices: Notices,
    val tasks: Tasks?,
    val classItems: List<ClassItem>,
    val plans: List<Plan>,
    val todos: List<Todo>,
)

/** "Ann, Ben, Cal and 2 more" */
fun listNames(names: List<String>) = if (names.size <= 3) names.joinToString(", ") else "${names.take(3).joinToString(", ")} and ${names.size - 3} more"

/** What a friend is doing now (friendNowText in app.js). */
fun friendNow(f: Friend, cal: SchoolCalendar, bell: Bell, now: SchoolNow): Pair<String, Boolean> {
    if (f.classes == null && f.lunches == null) return "Schedule hidden" to true
    val day = cal.dayInfo(now.date)
    if (!day.schoolDay) return "No school today" to true
    return when (val cur = bell.getCurrentPeriod(day.scheduleType, now.minutes)) {
        is Current.BeforeSchool -> "School hasn't started" to true
        is Current.AfterSchool -> "School's out" to true
        is Current.Passing -> "Passing period" to true
        is Current.InClass -> {
            val p = cur.period
            if (!Classes.isClassPeriod(p)) return p.label to false
            if (bell.isLunchPeriod(day.scheduleType, p)) {
                val lunch = f.lunchOn(day.dayLetter)
                if (bell.atLunch(day.scheduleType, lunch, now.minutes) != null) return "At $lunch Lunch" to false
            }
            val classes = f.classes ?: return "Shares lunch only" to true
            val c = Bell.classFor(classes, day.dayLetter, p)
            when {
                Bell.outOfSchool(c) -> "Out of school" to true
                c == null && p.advisory -> "Advisory" to false
                c == null -> "No class set" to true
                else -> c.name + (if (c.room.isNotEmpty()) " · Rm ${c.room}" else "") to false
            }
        }
    }
}

private suspend fun tasksOf(f: app.mhstoday.phone.data.Fetch): Tasks = try {
    Tasks.from(f.obj("/api/tasks"))
} catch (e: Api.HttpError) {
    if (e.status == 409) Tasks(true, false, null, emptyList(), emptyList()) else Tasks(true, true, e.message, emptyList(), emptyList())
} catch (e: app.mhstoday.phone.data.SiteData.NotSignedIn) { throw e } catch (e: Exception) {
    Tasks(true, true, e.message, emptyList(), emptyList())
}

@Composable
fun TodayScreen(snap: Snapshot, go: (String) -> Unit) {
    val cal = snap.calendar
    // the clock: a fresh "now" every 15 seconds, as the site does
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(15_000); nowMs = System.currentTimeMillis() } }
    val now = cal?.let { SimpleMode.schoolNow(it.tz, snap.offsetMs, nowMs) }
    val today = now?.date?.toString() ?: ""

    val loader = rememberLoader(snap.signedIn, today.take(7)) {
        coroutineScope {
            val me = async { User.from(obj("/api/me").optJSONObject("user")) }
            // (mhstoday.com shows events to signed-in people only now: signed out, Today goes on without them,
            // offline too: the site's "sign in" answer is never saved, so there is no copy to fall back on)
            val events = async {
                try { arr("/api/events").objects().map(Event::from) } catch (e: java.io.IOException) { if (snap.signedIn) throw e else emptyList() }
            }
            val notices = async { Notices.from(obj("/api/notices")) }
            val user = me.await()
            val from = Fmt.addDays(today, -3); val to = Fmt.addDays(today, 21)
            if (user == null) {
                TodayData(null, emptyMap(), emptyList(), events.await(), notices.await(), null, emptyList(), emptyList(), emptyList())
            } else {
                val classes = async { Bell.classesFromJson(obj("/api/classes")) }
                val plans = async { maybe { arr("/api/plans?from=$from&to=$to").objects().map(Plan::from) } ?: emptyList() }
                if (user.teacher) {
                    TodayData(user, classes.await(), emptyList(), emptyList(), notices.await(), null, emptyList(), plans.await(), emptyList())
                } else {
                    val friends = async { obj("/api/friends").optJSONArray("friends")?.objects()?.map(Friend::from) ?: emptyList() }
                    val tasks = async { tasksOf(this@rememberLoader) }
                    val items = async { maybe { arr("/api/classwork").objects().map(ClassItem::from) } ?: emptyList() }
                    val todos = async { maybe { arr("/api/todos").objects().map(Todo::from) } ?: emptyList() }
                    TodayData(user, classes.await(), friends.await(), events.await(), notices.await(), tasks.await(), items.await(), plans.await(), todos.await())
                }
            }
        }
    }

    var viewDate by rememberSaveable { mutableStateOf<String?>(null) }
    if (cal == null || now == null) {
        Page(null) { item { Muted(if (snap.syncing) "Getting the school calendar…" else "Connect to the internet once to get the school calendar.", Modifier.padding(32.dp), center = true) } }
        return
    }
    val bell = remember(cal) { Bell(cal) }
    val todayInfo = cal.dayInfo(now.date)
    val shown = viewDate ?: if (todayInfo.schoolDay) today else Fmt.nextSchoolDay(cal, today)
    val view = shown?.let { Fmt.date(it) }?.let { cal.dayInfo(it) }
    val isToday = shown == today
    val d = loader.value
    val actions = rememberActions()

    // the day's lunch menu and what the school's calendars have that day
    val lunch = rememberLoader(shown, snap.signedIn) {
        if (view?.schoolDay == true) Lunch.from(obj("/api/lunch?date=$shown")) else null
    }
    val schoolCal = rememberLoader(shown, snap.signedIn) {
        if (snap.signedIn) maybe { obj("/api/school-calendars/day?date=$shown").optJSONArray("events")?.objects()?.map(CalItem::from) } ?: emptyList() else emptyList()
    }

    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        val m = TodayModel(cal, bell, now, today, shown, view, isToday, d)
        item { DayHead(m, todayInfo, go, setDate = { viewDate = if (it == today) null else it }, viewing = viewDate != null, actions = actions, reload = { loader.reload() }) }
        if (isToday && view?.schoolDay == true) item { NowCard(m) }
        val countdowns = d.notices.countdowns.filter { it.date >= today }
        if (countdowns.isNotEmpty()) item {
            SiteCard(title = "Countdowns") {
                for (c in countdowns) {
                    val days = (Fmt.date(c.date)!!.toEpochDay() - now.date.toEpochDay())
                    var school = 0
                    var t = now.date
                    while (t.toString() < c.date && school < 400) { if (cal.dayInfo(t).schoolDay) school++; t = t.plusDays(1) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (days == 0L) "Today" else days.toString(), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = site.primary, modifier = Modifier.widthIn(min = 56.dp))
                        Column {
                            Text(if (days == 0L) c.title else "day${if (days == 1L) "" else "s"} until ${c.title}", color = site.text, fontSize = 15.sp)
                            if (days > 1) Muted("$school school day${if (school == 1) "" else "s"}", size = 13.sp)
                        }
                    }
                }
            }
        }
        item { ScheduleCard(m, go) }
        item { WeeksCard(m, setDate = { viewDate = if (it == today) null else it }) }
        if (d.me != null && !d.me.teacher) item { DueSoonCard(m, go, actions, reload = { loader.reload() }) }
        item {
            SiteCard(title = "Lunch menu", aside = { LinkButton("Full menu") { go("lunch") } }) {
                val l = lunch.value
                when {
                    view?.schoolDay != true -> Muted("No school, no lunch.")
                    l == null -> Muted(lunch.error ?: "Loading…")
                    !l.available -> Muted(if (l.error == "not-configured") "Lunch menu not set up." else "No menu posted.")
                    else -> for (s in l.sections.take(4)) Column {
                        s.title?.let { Strong(it, size = 15.sp) }
                        Muted(s.items.filter { it.kind == "food" }.take(3).joinToString(", ") { it.name })
                    }
                }
            }
        }
        val sc = schoolCal.value.orEmpty()
        if (sc.isNotEmpty()) item {
            SiteCard(title = if (isToday) "At school today" else "At school ${Fmt.shortDay(shown ?: today)}") {
                for (e in sc.take(8)) Column {
                    Row(verticalAlignment = Alignment.CenterVertically) { e.calendar?.let { Badge(it, site.border, site.text); HGap() }; Strong(e.title, size = 15.sp) }
                    Muted((e.time?.let { Fmt.time(it) + (if (e.endTime != null && e.endDate == null) " – ${Fmt.time(e.endTime)}" else "") }
                        ?: e.endDate?.let { "Until ${Fmt.shortDay(it)}" } ?: "All day") + (e.location?.let { " · $it" } ?: ""), size = 13.sp)
                }
                if (sc.size > 8) Muted("and ${sc.size - 8} more on the Calendar page", size = 13.sp)
            }
        }
        if (d.me == null || !d.me.teacher) item {
            SiteCard(title = "Upcoming events", aside = { if (d.me != null) LinkButton("All events") { go("events") } }) {
                val upcoming = d.events.filter { it.end >= today }.take(5)
                if (d.me == null) LinkButton("Sign in to see events") { go("account") }
                else if (upcoming.isEmpty()) Muted("Nothing coming up.")
                for (e in upcoming) Column {
                    Strong(e.title, size = 15.sp)
                    Muted(Fmt.eventWhen(e, today) + (e.location?.let { " · $it" } ?: ""), size = 13.sp)
                }
            }
        }
        if (d.me == null || !d.me.teacher) item {
            SiteCard(title = "Friends right now") {
                when {
                    d.me == null -> LinkButton("Sign in to see where your friends are") { go("account") }
                    d.friends.isEmpty() -> Muted("No friends yet.")
                    else -> for (f in d.friends) {
                        val (text, muted) = friendNow(f, cal, bell, now)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AvatarView(f.name, f.avatar, 26.dp); HGap(8.dp)
                            Strong(f.name, size = 15.sp, modifier = Modifier.weight(1f))
                            Text(text, fontSize = 13.sp, color = if (muted) site.muted else site.text)
                        }
                    }
                }
            }
        }
    }
}

/** What the page draws from (model() in index.js). */
class TodayModel(
    val cal: SchoolCalendar, val bell: Bell, val now: SchoolNow, val today: String,
    val viewDate: String?, val view: DayInfo?, val isToday: Boolean, val d: TodayData,
)

@Composable
private fun DayHead(m: TodayModel, todayInfo: DayInfo, go: (String) -> Unit, setDate: (String?) -> Unit, viewing: Boolean, actions: Actions, reload: () -> Unit) {
    val v = m.view
    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (v == null || m.viewDate == null) { Muted("There are no school days on the calendar yet."); return }
        for (a in m.d.notices.announcements) Notice(a.text, error = a.urgent)
        Text(Fmt.longDay(m.viewDate), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = site.text)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (v.schoolDay) {
                if (v.dayLetter != null) Badge("Day ${v.dayLetter}", site.primary, site.onPrimary) else Badge("Day ?", site.border, site.muted)
                HGap(); Muted(Fmt.scheduleTitle(v.scheduleType, m.bell), size = 15.sp)
            } else Muted(Fmt.noSchool(v), size = 15.sp)
        }
        if (!todayInfo.schoolDay && m.viewDate != m.today) Notice("${Fmt.noSchool(todayInfo)} today. Showing the next school day.")
        val me = m.d.me
        if (me?.teacherPending == true) Notice("Your teacher account is waiting for an MHS Today admin to approve it. Meanwhile you can set up the classes you teach.")
        if (me?.semesterPrompt == true) Notice(if (me.teacher) "Semester 2 has started. Are the classes you teach still the same?" else "Semester 2 has started. Check your classes: new ones, new teachers, rooms or lunch?") {
            LinkButton("Update") { go("classes") }
            LinkButton("Same", enabled = !actions.busy) { actions.run("Got it", then = reload) { send("POST", "/api/me/semester") } }
        }
        if (me?.unreadFeedback == true) Notice("We answered your feedback.") { TextButton(onClick = { go("feedback") }) { Text("See the reply") } }
        if (v.schoolDay && v.dayLetter == null) Notice("The day letter hasn't been set yet, so classes can't be matched to today.")
        val prev = Fmt.nextSchoolDay(m.cal, m.viewDate, -1)
        val next = Fmt.nextSchoolDay(m.cal, m.viewDate, 1)
        DayNav(prev?.let { { setDate(it) } }, next?.let { { setDate(it) } }, if (viewing) ({ setDate(null) }) else null) {
            LinkButton("Simple mode") { go("simple") }
        }
    }
}

/** "What's happening now" (updateLive in index.js). */
@Composable
private fun NowCard(m: TodayModel) {
    val v = m.view ?: return
    val classes = m.d.classes
    val periods = m.bell.periods(v.scheduleType)
    val cur = m.bell.getCurrentPeriod(v.scheduleType, m.now.minutes)
    val minutes = m.now.minutes
    fun nameFor(p: Period?): String? {
        if (p == null) return null
        val c = Bell.classFor(classes, v.dayLetter, p)
        if (Bell.outOfSchool(c)) return "out of school (${c!!.name})"
        if (p.advisory && c != null) return if (c.name == "Advisory") c.room.takeIf { it.isNotEmpty() }?.let { "Rm $it" } else c.name + (if (c.room.isNotEmpty()) " (Rm ${c.room})" else "")
        return c?.let { it.name + (if (it.room.isNotEmpty()) " (Rm ${it.room})" else "") }
    }
    fun periodText(p: Period) = p.label + (nameFor(p)?.let { " – $it" } ?: "")
    fun off(p: Period) = Bell.outOfSchool(Bell.classFor(classes, v.dayLetter, p))
    fun backFor(from: Int) = periods.drop(from).firstOrNull { !off(it) }
    val t = Fmt::time
    var title: String; var detail: String? = null
    when (cur) {
        is Current.InClass -> {
            val lunch = if (m.bell.isLunchPeriod(v.scheduleType, cur.period)) Bell.lunchFor(classes, v.dayLetter) else null
            val eating = lunch?.let { m.bell.atLunch(v.scheduleType, it, minutes) }
            if (off(cur.period)) {
                val back = backFor(periods.indexOf(cur.period) + 1)
                title = "Out of school (${Bell.classFor(classes, v.dayLetter, cur.period)?.name})"
                detail = back?.let { "Back for ${periodText(it)} at ${t(it.start)}" } ?: "Nothing else today"
            } else if (eating != null) {
                title = "$lunch Lunch · ${Fmt.minutes(eating)} left"
                detail = if (eating < cur.minutesLeft) "Then back to ${periodText(cur.period)} until ${t(cur.period.end)}"
                else cur.next?.let { "Next: ${periodText(it)} at ${t(it.start)}" }
            } else {
                title = "${cur.period.label} · ${Fmt.minutes(cur.minutesLeft)} left"
                val n = cur.period.note
                val inNote = if (n != null && minutes < Bell.toMinutes(n.end)) "${n.text} until ${t(n.end)}" else null
                detail = listOfNotNull(inNote, nameFor(cur.period), cur.next?.let { "Next: ${periodText(it)} at ${t(it.start)}" } ?: "Last period of the day").joinToString(" · ")
            }
        }
        is Current.BeforeSchool -> {
            val late = if (off(cur.next)) backFor(periods.indexOf(cur.next)) else null
            if (late != null) {
                title = "Your day starts at ${t(late.start)} (in ${Fmt.minutes(Bell.toMinutes(late.start) - minutes)})"
                detail = "First up: ${periodText(late)}"
            } else {
                title = "School starts at ${t(cur.next.start)} (in ${Fmt.minutes(cur.minutesUntil)})"
                detail = "First up: ${periodText(cur.next)}"
            }
        }
        is Current.Passing -> {
            title = "Passing period · ${cur.next.label} starts in ${Fmt.minutes(cur.minutesUntil)}"
            detail = "Next: ${periodText(cur.next)} at ${t(cur.next.start)}"
        }
        Current.AfterSchool -> { title = "School's out for today"; detail = "Use “Next →” to see the next school day." }
    }
    SiteCard(Modifier.background(site.current, RoundedCornerShape(12.dp))) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = site.text)
        detail?.let { Muted(it, size = 15.sp) }
    }
}

@Composable
private fun ScheduleCard(m: TodayModel, go: (String) -> Unit) {
    val v = m.view
    val d = m.d
    SiteCard(title = "Schedule") {
        if (v == null || !v.schoolDay) { Muted(v?.let { Fmt.noSchool(it) } ?: "No school days found."); return@SiteCard }
        val hasAny = d.classes.isNotEmpty()
        if (v.dayLetter != null && (d.me == null || !hasAny)) {
            if (d.me != null) LinkButton("Add your classes on My classes to see them here") { go("classes") }
            else LinkButton("Sign in to see your own classes here") { go("account") }
        }
        val cur = if (m.isToday) m.bell.getCurrentPeriod(v.scheduleType, m.now.minutes) else null
        val curPeriod = (cur as? Current.InClass)?.period
        for (p in m.bell.periods(v.scheduleType)) {
            val c = Bell.classFor(d.classes, v.dayLetter, p)
            val now = p == curPeriod
            Column(
                Modifier.fillMaxWidth().background(if (now) site.current else Color.Transparent, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.width(134.dp)) {
                        Strong(p.label, size = 14.sp)
                        Muted("${Fmt.time(p.start)} – ${Fmt.time(p.end)}", size = 12.sp)
                        p.note?.let { Muted("${it.text} until ${Fmt.time(it.end)}", size = 11.sp) }
                    }
                    Column(Modifier.weight(1f)) { ClassCell(p, c, m, hasAny, go) }
                }
            }
        }
    }
}

@Composable
private fun ClassCell(p: Period, c: SchoolClass?, m: TodayModel, hasAny: Boolean, go: (String) -> Unit) {
    val v = m.view!!
    val d = m.d
    val teacher = d.me?.teacher == true
    if (!Classes.isClassPeriod(p)) { p.info?.let { Muted(it, size = 13.sp) }; return }
    fun buddies(key: String) = d.friends.filter { f -> f.classes != null && Classes.sameClass(f.classes[key], c) }.map { it.name }
    if (p.advisory) {
        if (c == null) { Muted("Advisory", size = 14.sp); if (d.me != null) LinkButton("Add your advisory") { go("classes") }; return }
        Strong(c.name + (if (c.room.isNotEmpty()) " · Rm ${c.room}" else ""), size = 15.sp)
        if (c.teacher.isNotEmpty()) Muted(c.teacher, size = 13.sp)
        buddies(Bell.ADVISORY).takeIf { it.isNotEmpty() }?.let { Small("With ${listNames(it)}", color = site.ok) }
        PlanLine(Bell.ADVISORY, m)
        return
    }
    val key = Bell.periodBlock(p, v.dayLetter)
    val block = Classes.blockInfo(key)
    if (Bell.outOfSchool(c)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Dot(block?.color); HGap(); Strong("Out of school", size = 15.sp) }
        Muted("${block?.label ?: ""} · ${c!!.name}", size = 13.sp)
        return
    }
    if (c != null && key != null) {
        Row(verticalAlignment = Alignment.CenterVertically) { Dot(block?.color); HGap(); Strong(c.name + (if (c.room.isNotEmpty()) " · Rm ${c.room}" else ""), size = 15.sp) }
        Muted(listOfNotNull(block?.label, c.teacher.ifEmpty { null }).joinToString(" · "), size = 13.sp)
        buddies(key).takeIf { it.isNotEmpty() }?.let { Small("With ${listNames(it)}", color = site.ok) }
        PlanLine(key, m)
        val last = Fmt.addDays(m.viewDate!!, 3)
        for (i in d.classItems.filter { it.block == key && it.due >= m.viewDate && it.due <= last }) Row(verticalAlignment = Alignment.CenterVertically) {
            KindBadge(i.kind, KIND_LABEL[i.kind] ?: i.kind); HGap(); Small("${i.title} · ${Fmt.relLower(i.due, m.today)}")
        }
        if (m.bell.isLunchPeriod(v.scheduleType, p)) {
            val lunch = Bell.lunchFor(d.classes, v.dayLetter)
            if (lunch == null) { if (d.me != null) LinkButton("Lunch not set: pick A, B or C") { go("classes") } }
            else m.bell.lunchTimes(v.scheduleType, lunch)?.let { Muted("$lunch Lunch ${Fmt.time(it.start)} – ${Fmt.time(it.end)}", size = 13.sp) }
        }
        return
    }
    if (block == null) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(block.color); HGap()
        when {
            d.me != null && hasAny && !teacher -> { Muted("${block.label}: not set.", size = 13.sp); LinkButton("Add it") { go("classes") } }
            teacher && hasAny -> Muted("${block.label} · no class", size = 13.sp)
            else -> Muted(block.label, size = 13.sp)
        }
    }
}

/** The teacher's lesson plan for this class on the day shown. */
@Composable
private fun PlanLine(key: String, m: TodayModel) {
    val plan = m.d.plans.firstOrNull { it.block == key && it.date == m.viewDate } ?: return
    val teacher = m.d.me?.teacher == true
    Column(Modifier.padding(top = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Strong(if (teacher) "Your plan: " else "In class: ", size = 14.sp)
            plan.assess?.let { Badge(if (it == "test") "Test today" else "Quiz today"); HGap() }
            plan.title?.let { Small(it) }
        }
        plan.objective?.let { Small("Goal: $it") }
        plan.text?.let { Small(it) }
        plan.agenda.forEachIndexed { i, a -> Small("${i + 1}. $a") }
        plan.homework?.let { Small("Homework: $it") }
        if (plan.links.isNotEmpty()) {
            val context = androidx.compose.ui.platform.LocalContext.current
            for (l in plan.links) Small(l.label ?: l.url, color = site.link, modifier = Modifier.clickable { app.mhstoday.phone.ui.web.WebPageActivity.open(context, l.url) })
        }
    }
}

private val SHORT_TYPES = mapOf("advisory" to "Advisory", "early_release" to "Early rel.")
private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri")

/** Two weeks at a glance, Monday to Friday; a school day opens its schedule. */
@Composable
private fun WeeksCard(m: TodayModel, setDate: (String) -> Unit) {
    val today = m.now.date
    val wd = today.dayOfWeek.value % 7 // 0 = Sunday, as in JavaScript
    val monday = today.plusDays(if (wd == 0) 1L else if (wd == 6) 2L else 1L - wd)
    SiteCard(title = "Next 2 weeks") {
        for (week in 0..1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0..4) {
                val d = monday.plusDays(week * 7L + i)
                val ds = d.toString()
                val v = m.cal.dayInfo(d)
                val note = if (v.schoolDay) (if (v.scheduleType == "daily") "" else SHORT_TYPES[v.scheduleType] ?: m.bell.scheduleName(v.scheduleType)) else v.label.ifEmpty { "No school" }
                val bg = when { ds == m.viewDate -> site.primary; ds == m.today -> site.current; !v.schoolDay -> site.border; else -> Color.Transparent }
                val fg = if (ds == m.viewDate) site.onPrimary else site.text
                Column(
                    Modifier.weight(1f).background(bg, RoundedCornerShape(8.dp))
                        .then(if (v.schoolDay) Modifier.clickable { setDate(ds) } else Modifier)
                        .padding(vertical = 6.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("${WEEKDAYS[i]} ${d.monthValue}/${d.dayOfMonth}", fontSize = 11.sp, color = fg.copy(alpha = if (ds < m.today) 0.5f else 0.8f))
                    Text(if (v.schoolDay) (v.dayLetter?.toString() ?: "?") else "–", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = fg.copy(alpha = if (ds < m.today) 0.5f else 1f))
                    Text(note, fontSize = 10.sp, color = fg.copy(alpha = 0.7f), maxLines = 1)
                }
            }
        }
    }
}

/** Due soon: your to-dos, classmates' tests and assignments, and your Google Tasks, for the next week. */
@Composable
private fun DueSoonCard(m: TodayModel, go: (String) -> Unit, actions: Actions, reload: () -> Unit) {
    val d = m.d
    val t = m.today
    val week = Fmt.addDays(t, 7)
    val copied = d.todos.filter { !it.done }.map { "${it.due}|${it.title.lowercase()}" }.toSet()
    data class Row4(val title: String, val kind: String?, val due: String, val sub: String, val todo: Todo?)
    val fromClass = d.classItems.filter { it.due in t..week && "${it.due}|${KIND_LABEL[it.kind]}: ${it.title}".lowercase() !in copied }
        .map { Row4(it.title, it.kind, it.due, it.className, null) }
    val tasks = d.tasks
    val tasksOn = tasks != null && tasks.available && tasks.connected && tasks.error == null
    val mine = if (tasksOn) tasks!!.tasks.filter { it.due != null && it.due <= week }.map { Row4(it.title, null, it.due!!, "My Google Tasks", null) } else emptyList()
    val own = d.todos.filter { !it.done && it.due != null && it.due <= week }.map { Row4(it.title, null, it.due!!, it.className ?: "My to-do list", it) }
    val soon = (own + fromClass + mine).sortedBy { it.due }.take(8)
    val undated = d.todos.count { !it.done && it.due == null }
    SiteCard(title = "Due soon", aside = { LinkButton("Assignments") { go("assignments") } }) {
        if (soon.isEmpty()) Muted("Nothing due in the next week. Add to your to-do list so you don't forget something.")
        for (x in soon) Row(verticalAlignment = Alignment.CenterVertically) {
            if (x.todo != null) Checkbox(checked = false, enabled = !actions.busy, onCheckedChange = {
                actions.run("Done!", then = reload) { send("PUT", "/api/todos/${x.todo.id}", JSONObject().put("done", true)) }
            }) else Box(Modifier.width(48.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    x.kind?.let { KindBadge(it, KIND_LABEL[it] ?: it); HGap() }
                    Strong(x.title, size = 15.sp)
                }
                Text(
                    (if (x.due < t) "Overdue · ${Fmt.relativeDay(x.due, t)}" else Fmt.due(x.due, t)) + " · ${x.sub}",
                    fontSize = 13.sp, color = if (x.due < t) site.danger else site.muted,
                )
            }
        }
        if (undated > 0) Muted("$undated more on your to-do list with no date.", size = 13.sp)
    }
}
