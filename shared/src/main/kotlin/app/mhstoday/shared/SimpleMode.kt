package app.mhstoday.shared

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong

// A port of the state() and paintSchedule() parts of MHS Today's public/js/pages/simple.js: the
// block you're in, the time left and what's next, worked out on the watch from the saved calendar
// and your classes, so it keeps going with no connection.

/** The date and minutes since midnight (with fractions) in the school's time zone. */
data class SchoolNow(val date: LocalDate, val minutes: Double)

data class ScheduleRow(
    val start: String,
    val end: String,
    val name: String,
    val note: String?,
    val lunch: String?, // "A" | "B" | "C" for a lunch row
    val block: String?, // the color block (or "advisory") the row's class is in
    val now: Boolean,
    val done: Boolean,
)

data class SimpleState(
    val now: SchoolNow,
    val day: DayInfo,
    val title: String,
    val left: Double?, // minutes
    val leftLabel: String,
    val next: String?,
    val current: Period?,
    val block: String?, // the color of the class you're in, for the accent dot
    val schedule: List<ScheduleRow>,
    val scheduleName: String,
    val short: String = title, // for small spaces: "Chemistry", "Hr 3", "B Lunch", "Passing"
    val nextShort: String? = next, // for small spaces: "Next: Spanish 2 · 10:56 AM"
)

/** The next school day and its blocks: what a widget shows once today has no more school. */
data class Upcoming(
    val day: DayInfo,
    val rows: List<ScheduleRow>,
    val scheduleName: String,
    val whenText: String, // "Tomorrow", "Monday", "Monday, Jan 4"
    val daysAway: Int,
) {
    /** The first block that isn't a lunch row. */
    val first: ScheduleRow? get() = rows.firstOrNull { it.lunch == null }
}

class SimpleMode(
    private val calendar: SchoolCalendar,
    private val classes: Map<String, SchoolClass>,
    private val h24: Boolean = false,
) {
    private val bell = Bell(calendar)

    fun fmtTime(hhmm: String): String = if (h24) hhmm.replace(Regex("^0(?=\\d:)"), "") else Bell.formatTime(hhmm)

    private fun periodName(day: DayInfo, p: Period): String {
        val c = Bell.classFor(classes, day.dayLetter, p)
        if (Bell.outOfSchool(c)) return "${p.label} – out of school"
        return if (c != null && !(p.advisory && c.name == "Advisory")) "${p.label} – ${c.name}" else p.label
    }

    // your class's name, or "Hr 3" / "Advisory" / "Speaker 1" (a custom schedule's period)
    private fun shortName(day: DayInfo, p: Period): String {
        val c = Bell.classFor(classes, day.dayLetter, p)
        if (c != null && !Bell.outOfSchool(c) && !(p.advisory && c.name == "Advisory")) return c.name
        return p.label.replace(Regex("""^Hour (\d).*"""), "Hr $1")
    }

    private fun noSchoolText(d: DayInfo) =
        (if (d.reason == "weekend") "Weekend" else "No school") + (if (d.label.isNotEmpty()) " – ${d.label}" else "")

    fun state(now: SchoolNow): SimpleState {
        val day = calendar.dayInfo(now.date)
        if (!day.schoolDay) {
            return SimpleState(now, day, noSchoolText(day), null, "left", nextSchoolDayText(day), null, null, emptyList(), "",
                if (day.reason == "weekend") "Weekend" else "No school")
        }
        val cur = bell.getCurrentPeriod(day.scheduleType, now.minutes)
        val lunch = if (cur is Current.InClass && bell.isLunchPeriod(day.scheduleType, cur.period)) Bell.lunchFor(classes, day.dayLetter) else null
        val eating = lunch?.let { bell.atLunch(day.scheduleType, it, now.minutes) }
        var title: String
        var left: Double? = null
        var leftLabel = "left"
        when {
            eating != null -> { title = "$lunch Lunch"; left = eating }
            cur is Current.InClass -> { title = periodName(day, cur.period); left = cur.minutesLeft }
            cur is Current.Passing -> { title = "Passing period"; left = cur.minutesUntil; leftLabel = "until the bell" }
            cur is Current.BeforeSchool -> { title = "Before school"; left = cur.minutesUntil; leftLabel = "until school starts" }
            else -> title = "School's out"
        }
        val current = (cur as? Current.InClass)?.period
        val next: Period? = when (cur) {
            is Current.InClass -> cur.next
            is Current.Passing -> cur.next
            is Current.BeforeSchool -> cur.next
            Current.AfterSchool -> null
        }
        val nextText = when {
            // at lunch in the middle of the block (A or B lunch): back to the same class first
            eating != null && cur is Current.InClass && eating < cur.minutesLeft ->
                "Then: back to ${periodName(day, cur.period)} until ${fmtTime(cur.period.end)}"
            next != null -> "Next: ${periodName(day, next)} at ${fmtTime(next.start)}"
            cur is Current.InClass -> "Last block of the day"
            else -> null
        }
        val block = if (eating != null) null else Bell.periodBlock(current, day.dayLetter)
        val nextShort = when {
            eating != null && cur is Current.InClass && eating < cur.minutesLeft ->
                "Then: ${shortName(day, cur.period)} · ${fmtTime(cur.period.end)}"
            next != null -> "Next: ${shortName(day, next)} · ${fmtTime(next.start)}"
            cur is Current.InClass -> "Last block of the day"
            else -> null
        }
        val short = when {
            eating != null -> "$lunch Lunch"
            cur is Current.InClass -> shortName(day, cur.period)
            cur is Current.Passing -> "Passing"
            cur is Current.BeforeSchool -> "School"
            else -> "Out"
        }
        return SimpleState(now, day, title, left, leftLabel, nextText, current, block, schedule(day, now, current), bell.scheduleName(day.scheduleType), short, nextShort)
    }

    /**
     * Once today has no more school (after the last bell, weekends, days off): when school is back and your first
     * class then, as the phone widgets show it: ("Back tomorrow · Day C", "First: Chemistry · 7:45 AM"). Null while
     * there's still school today (a countdown is running).
     */
    fun backLines(st: SimpleState): Pair<String, String?>? {
        if (st.left != null) return null
        val up = upcoming(st.now.date) ?: return null
        val back = "Back ${if (up.daysAway == 1) "tomorrow" else up.whenText}" + (up.day.dayLetter?.let { " · Day $it" } ?: "")
        return back to up.first?.let { "First: ${rowName(it)} · ${fmtTime(it.start)}" }
    }

    // On a day off the watch says when school is back ("Back Monday · Day C").
    private fun nextSchoolDayText(day: DayInfo): String? {
        val back = calendar.nextSchoolDay(day.date) ?: return null
        val info = calendar.dayInfo(back)
        val dayName = back.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US)
        val whenText = if (back == day.date.plusDays(1)) "tomorrow" else if (back.toEpochDay() - day.date.toEpochDay() < 7) dayName else
            "$dayName, ${back.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)} ${back.dayOfMonth}"
        return "Back $whenText" + (info.dayLetter?.let { " · Day $it" } ?: "")
    }

    /** The school day after [date] with its blocks (none marked now or done); null when the calendar has none. */
    fun upcoming(date: LocalDate): Upcoming? {
        val back = calendar.nextSchoolDay(date) ?: return null
        val info = calendar.dayInfo(back)
        val away = (back.toEpochDay() - date.toEpochDay()).toInt()
        val dayName = back.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US)
        val whenText = if (away == 1) "Tomorrow" else if (away < 7) dayName else
            "$dayName, ${back.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)} ${back.dayOfMonth}"
        return Upcoming(info, schedule(info, SchoolNow(back, -1.0), null), bell.scheduleName(info.scheduleType), whenText, away)
    }

    /** The next [count] weekdays from [date] on (today included), school or not, each with its schedule's name. */
    fun weekdays(date: LocalDate, count: Int = 5): List<Pair<DayInfo, String>> {
        val out = ArrayList<Pair<DayInfo, String>>()
        var d = date
        while (out.size < count) {
            if (d.dayOfWeek.value < 6) calendar.dayInfo(d).let { out.add(it to if (it.schoolDay) bell.scheduleName(it.scheduleType) else "") }
            d = d.plusDays(1)
        }
        return out
    }

    /** The day's blocks with the current one marked; lunch gets its own row after the hour it's in. */
    fun schedule(day: DayInfo, now: SchoolNow, current: Period?): List<ScheduleRow> {
        if (!day.schoolDay) return emptyList()
        val mine = Bell.lunchFor(classes, day.dayLetter)
        val mins = floor(now.minutes)
        val eating = mine != null && bell.atLunch(day.scheduleType, mine, now.minutes) != null
        val rows = ArrayList<ScheduleRow>()
        for (p in bell.periods(day.scheduleType)) {
            val start = Bell.toMinutes(p.start); val end = Bell.toMinutes(p.end)
            rows += ScheduleRow(
                start = p.start, end = p.end, name = periodName(day, p),
                note = p.note?.let { "${it.text} until ${fmtTime(it.end)}" },
                lunch = null, block = Bell.periodBlock(p, day.dayLetter),
                now = !eating && current != null && p.start == current.start,
                done = mins >= end && start < end,
            )
            if (bell.isLunchPeriod(day.scheduleType, p)) {
                for (l in if (mine != null) listOf(mine) else Bell.LUNCH_NAMES) {
                    val t = bell.lunchTimes(day.scheduleType, l) ?: continue
                    rows += ScheduleRow(
                        start = t.start, end = t.end, name = if (mine != null) "$l Lunch" else "$l Lunch · if it's yours",
                        note = null, lunch = l, block = null,
                        now = eating && l == mine,
                        done = mins >= Bell.toMinutes(t.end),
                    )
                }
            }
        }
        return rows
    }

    companion object {
        /** "Hour 3 – Chemistry" -> "Chemistry"; "Hour 3" stays; "B Lunch · if it's yours" -> "B Lunch". */
        fun rowName(r: ScheduleRow): String {
            val cut = r.name.indexOf(" – ")
            if (cut >= 0) return r.name.substring(cut + 3).let { if (it == "out of school") r.name else it }
            return r.name.removeSuffix(" · if it's yours")
        }

        /** The school's clock: the time zone from /api/calendar, corrected by the server's clock. */
        fun schoolNow(tz: String, offsetMs: Long, nowMs: Long = System.currentTimeMillis()): SchoolNow {
            val zone = try { ZoneId.of(tz) } catch (_: Exception) { ZoneId.of("America/Chicago") }
            val t = Instant.ofEpochMilli(nowMs + offsetMs).atZone(zone)
            return SchoolNow(t.toLocalDate(), t.hour * 60 + t.minute + t.second / 60.0) // whole seconds, as on the site
        }

        /** 50:27, or 1:05:09 */
        fun countdown(mins: Double): String {
            val s = max(0L, (mins * 60).roundToLong())
            val hh = s / 3600; val mm = (s % 3600) / 60; val ss = (s % 60).toString().padStart(2, '0')
            return if (hh > 0) "$hh:${mm.toString().padStart(2, '0')}:$ss" else "$mm:$ss"
        }

        /** "51 min", "1 h 5 min": never "0 min" before the bell. */
        fun minutesText(mins: Double): String {
            val n = max(1, ceil(mins - 1e-6).toInt())
            return if (n >= 60) "${n / 60} h ${n % 60} min" else "$n min"
        }
    }
}
