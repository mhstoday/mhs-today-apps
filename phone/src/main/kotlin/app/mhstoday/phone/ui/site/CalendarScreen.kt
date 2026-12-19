package app.mhstoday.phone.ui.site

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.CalItem
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import app.mhstoday.shared.Bell
import app.mhstoday.shared.DayInfo
import app.mhstoday.shared.SchoolCalendar
import app.mhstoday.shared.SimpleMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

private data class CalData(val me: User?, val items: List<CalItem>, val kinds: List<Pair<String, String>>)

/** The colors of each kind (style.css: .kind-event { --k: … }). */
private val KIND_COLORS = mapOf(
    "event" to 0xFF2F6FBF, "group" to 0xFF16A34A, "classwork" to 0xFFE0731D, "study" to 0xFF9B5DE5,
    "plan" to 0xFF0E9AA7, "todo" to 0xFFD6336C, "off" to 0xFF8A8F98, "cal" to 0xFFB45309,
)

private fun kindOf(i: CalItem) = if (i.kind == "cal") "cal:${i.cal}" else i.kind

/** Calendar (calendar.js): a month of everything: events, groups, tests, to-dos, plans, study, days off. */
@Composable
fun CalendarScreen(snap: Snapshot, go: (String) -> Unit) {
    val cal = snap.calendar
    val today = cal?.let { SimpleMode.schoolNow(it.tz, snap.offsetMs).date } ?: LocalDate.now()
    val loader = rememberLoader(snap.signedIn) {
        coroutineScope {
            val me = async { User.from(obj("/api/me").optJSONObject("user")) }
            val items = async { obj("/api/me/calendar/items").optJSONArray("items")?.objects()?.map(CalItem::from) ?: emptyList() }
            val schoolCals = async {
                maybe {
                    val sc = obj("/api/me/school-calendars")
                    if (!sc.optBoolean("enabled")) emptyList() else sc.optJSONArray("calendars")?.objects()?.filter { it.optBoolean("on") }
                        ?.map { "cal:${it.optString("id")}" to it.optString("label") } ?: emptyList()
                } ?: emptyList()
            }
            val user = me.await()
            val kinds = if (user?.teacher == true) listOfNotNull(if (user.teacherPending) null else "plan" to "My lesson plans", "group" to "My groups", "off" to "Days off")
            else listOf("event" to "Events", "group" to "My groups", "classwork" to "Tests & assignments", "todo" to "My to-dos", "plan" to "Lesson plans", "study" to "Study", "off" to "Days off")
            CalData(user, items.await(), kinds + schoolCals.await())
        }
    }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var earlier by rememberSaveable { mutableStateOf(false) }
    val hidden = remember { mutableStateListOf<String>() }
    val d = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (d == null || cal == null) return@Page
        val ym = YearMonth.parse(month)
        val first = YearMonth.from(today.minusDays(365)); val last = YearMonth.from(today.plusDays(365))
        val lettersFrom = cal.letterFixes.minByOrNull { it.date }?.date
        val shown = d.kinds.map { it.first }.filter { it !in hidden }.toSet()
        fun on(day: LocalDate): List<CalItem> {
            val s = day.toString()
            return d.items.filter { kindOf(it) in shown && it.date <= s && (it.endDate ?: it.date) >= s }.sortedBy { it.time ?: "" }
        }
        fun offDay(di: DayInfo) = "off" in shown && !di.schoolDay && di.reason != "weekend"
        fun note(di: DayInfo): String = if (!di.schoolDay) (if (di.reason == "weekend") "" else di.label.ifEmpty { "No school" })
            else listOfNotNull(if (di.dayLetter != null && lettersFrom != null && !di.date.isBefore(lettersFrom)) "Day ${di.dayLetter}" else null,
                if (di.scheduleType != "daily") Bell(cal).scheduleName(di.scheduleType) else null).joinToString(" · ")

        item { PageTitle("Calendar", if (d.me?.teacher == true) "Your lesson plans, the events of the groups you advise, and days off." else "Events, your clubs, tests and assignments, lesson plans, study sessions and days off, all in one place.") }
        item {
            SiteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.month(ym.atDay(1)), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = site.text, modifier = Modifier.weight(1f))
                    SecondaryButton("←", ym > first) { month = ym.minusMonths(1).toString(); picked = null; earlier = false }
                    HGap(4.dp)
                    SecondaryButton("Today", true) { month = YearMonth.from(today).toString(); picked = null; earlier = false }
                    HGap(4.dp)
                    SecondaryButton("→", ym < last) { month = ym.plusMonths(1).toString(); picked = null; earlier = false }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((k, label) in d.kinds) FilterChip(
                        selected = k !in hidden, onClick = { if (k in hidden) hidden.remove(k) else hidden.add(k) },
                        label = { Text(label, fontSize = 13.sp) },
                        leadingIcon = { Box(Modifier.size(8.dp).background(Color(KIND_COLORS[k.substringBefore(':')] ?: 0xFF888888), CircleShape)) },
                    )
                }
                MonthGrid(cal, ym, today, picked, ::on, ::offDay) { picked = if (picked == it) null else it }
            }
        }
        picked?.let { p -> item { SiteCard { DayList(cal, LocalDate.parse(p), today, on(LocalDate.parse(p)), offDay(cal.dayInfo(LocalDate.parse(p))), note(cal.dayInfo(LocalDate.parse(p)))) } } }
        // every day of the month with something on it, from today (the earlier ones a tap away)
        val days = (1..ym.lengthOfMonth()).map { ym.atDay(it) }.filter { on(it).isNotEmpty() || offDay(cal.dayInfo(it)) }
        val from = if (YearMonth.from(today) == ym && !earlier) today else ym.atDay(1)
        val before = days.count { it.isBefore(from) }
        val agenda = days.filter { !it.isBefore(from) }
        if (before > 0) item { SecondaryButton("Show $before earlier day${if (before == 1) "" else "s"} this month") { earlier = true } }
        if (agenda.isEmpty()) item { Muted(if (shown.isEmpty()) "Every filter above is off." else if (before > 0) "Nothing else this month." else "Nothing this month.") }
        for (day in agenda) item { SiteCard { DayList(cal, day, today, on(day), offDay(cal.dayInfo(day)), note(cal.dayInfo(day))) } }
    }
}

@Composable
private fun MonthGrid(cal: SchoolCalendar, ym: YearMonth, today: LocalDate, picked: String?, on: (LocalDate) -> List<CalItem>, offDay: (DayInfo) -> Boolean, pick: (String) -> Unit) {
    var d = ym.atDay(1)
    while (d.dayOfWeek != DayOfWeek.MONDAY) d = d.minusDays(1)
    Row(Modifier.fillMaxWidth()) { for (w in listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")) Muted(w, Modifier.weight(1f), size = 11.sp, center = true) }
    while (!d.isAfter(ym.atEndOfMonth()) || d.dayOfWeek != DayOfWeek.MONDAY) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(7) {
                val day = d
                val di = cal.dayInfo(day)
                val list = on(day)
                val inMonth = YearMonth.from(day) == ym
                val off = offDay(di)
                val bg = when {
                    day.toString() == picked -> site.primary
                    day == today -> site.current
                    off -> site.border
                    else -> Color.Transparent
                }
                val fg = if (day.toString() == picked) site.onPrimary else site.text
                Column(
                    Modifier.weight(1f).aspectRatio(0.85f).background(bg, RoundedCornerShape(6.dp))
                        .border(if (day == today) 1.dp else 0.dp, if (day == today) site.gold else Color.Transparent, RoundedCornerShape(6.dp))
                        .clickable { pick(day.toString()) }.padding(2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(day.dayOfMonth.toString(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg.copy(alpha = if (inMonth) (if (di.reason == "weekend") 0.55f else 1f) else 0.3f))
                    if (di.schoolDay && di.dayLetter != null) Text(di.dayLetter.toString(), fontSize = 10.sp, color = fg.copy(alpha = if (inMonth) 0.7f else 0.3f))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (i in list.take(4)) Box(Modifier.size(5.dp).background(Color(KIND_COLORS[i.kind] ?: 0xFF888888).copy(alpha = if (inMonth) 1f else 0.3f), CircleShape))
                    }
                }
                d = d.plusDays(1)
            }
        }
    }
}

/** One day's list: its letter, a day off, and each thing on it. */
@Composable
private fun DayList(cal: SchoolCalendar, d: LocalDate, today: LocalDate, list: List<CalItem>, off: Boolean, note: String) {
    val di = cal.dayInfo(d)
    val s = d.toString()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Strong(Fmt.longDay(s), size = 16.sp, color = if (d == today) site.primary else site.text)
        if (!off && note.isNotEmpty()) { HGap(); Muted(note, size = 13.sp) }
    }
    if (off) KindLine("off") { Strong(di.label.ifEmpty { "No school" }, size = 15.sp) }
    for (i in list) KindLine(i.kind) {
        val single = i.endDate == null || i.endDate == i.date
        val whenText = when {
            single -> i.time?.let { Fmt.time(it) + (i.endTime?.let { e -> " – ${Fmt.time(e)}" } ?: "") } ?: "All day"
            s == i.date -> i.time?.let { "Starts ${Fmt.time(it)}" } ?: "All day"
            s == i.endDate && i.time != null && i.endTime != null -> "Ends ${Fmt.time(i.endTime)}"
            else -> "All day"
        }
        Muted(listOfNotNull(whenText, i.group, i.location).joinToString(" · "), size = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            i.calendar?.let { Badge(it, site.border, site.text); HGap() }
            Strong(i.title, size = 15.sp)
        }
        i.details?.takeIf { it.isNotBlank() }?.let { Small(it.removePrefix("Lesson plan from ").let { t -> if (t != it) t.substringAfter(":\n") else t }) }
    }
    if (list.isEmpty() && !off) Muted("Nothing on this day.", size = 13.sp)
}

@Composable
private fun KindLine(kind: String, content: @Composable () -> Unit) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Box(Modifier.width(4.dp).height(38.dp).background(Color(KIND_COLORS[kind] ?: 0xFF888888), RoundedCornerShape(2.dp)))
        HGap(8.dp)
        Column { content() }
    }
}
