package app.mhstoday.phone.ui.site

import app.mhstoday.phone.data.Event
import app.mhstoday.shared.Bell
import app.mhstoday.shared.DayInfo
import app.mhstoday.shared.SchoolCalendar
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/** The site's ways of writing dates and times (public/js/app.js). Dates are "yyyy-mm-dd". */
object Fmt {
    private val LONG = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)
    private val SHORT = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

    fun date(d: String): LocalDate? = try { LocalDate.parse(d) } catch (_: Exception) { null }
    fun iso(d: LocalDate): String = d.toString()
    fun addDays(d: String, n: Long): String = date(d)?.plusDays(n)?.toString() ?: d

    fun longDay(d: String) = date(d)?.format(LONG) ?: d
    fun shortDay(d: String) = date(d)?.format(SHORT) ?: d
    fun month(d: LocalDate): String = d.format(MONTH)

    fun relativeDay(d: String, today: String): String = when (d) {
        today -> "Today"
        addDays(today, 1) -> "Tomorrow"
        addDays(today, -1) -> "Yesterday"
        else -> shortDay(d)
    }

    private fun lowerToday(s: String) = if (s == "Today" || s == "Tomorrow") s.lowercase() else s

    /** "Due tomorrow", "Due Mon, Oct 5" */
    fun due(d: String, today: String) = "Due ${lowerToday(relativeDay(d, today))}"
    fun relLower(d: String, today: String) = lowerToday(relativeDay(d, today))

    /** "51 min", "1 h 5 min" */
    fun minutes(mins: Double): String {
        val n = max(1, ceil(mins - 1e-9).toInt())
        return if (n >= 60) "${n / 60} h ${n % 60} min" else "$n min"
    }

    fun time(hhmm: String?): String = if (hhmm.isNullOrEmpty()) "" else try { Bell.formatTime(hhmm) } catch (_: Exception) { hhmm }

    private val SCHEDULE_NAMES = mapOf("daily" to "Daily schedule", "advisory" to "Advisory day", "early_release" to "Early release")
    fun scheduleTitle(key: String, bell: Bell) = SCHEDULE_NAMES[key] ?: bell.scheduleName(key)

    fun noSchool(d: DayInfo) = (if (d.reason == "weekend") "Weekend" else "No school") + if (d.label.isNotEmpty()) " – ${d.label}" else ""

    private val WEEKDAY_SHORT = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    /** "Today · 3:00 – 5:00 PM", "Fri, Oct 23 – Sun, Oct 25", "Every Tue & Thu · 3:00 – 4:30 PM · next Thu, Oct 22" */
    fun eventWhen(e: Event, today: String): String {
        val t = { x: String -> time(x) }
        val day = { d: String -> relativeDay(d, today) }
        val r = e.repeat
        if (r != null) {
            val days = r.days.mapNotNull { WEEKDAY_SHORT.getOrNull(it) }
            val list = if (days.size > 1) days.dropLast(1).joinToString(", ") + " & " + days.last() else days.firstOrNull() ?: ""
            val at = e.time?.let { " · ${t(it)}${e.endTime?.let { x -> " – ${t(x)}" } ?: ""}" } ?: ""
            return "Every $list$at" + (e.next?.let { " · next ${lowerToday(day(it))}" } ?: " · no more meetings")
        }
        if (e.endDate == null) return day(e.date) + (e.time?.let { " · ${t(it)}${e.endTime?.let { x -> " – ${t(x)}" } ?: ""}" } ?: "")
        if (e.time == null) return "${day(e.date)} – ${day(e.endDate)}"
        return "${day(e.date)}, ${t(e.time)} – ${day(e.endDate)}" + (e.endTime?.let { ", ${t(it)}" } ?: "")
    }

    fun nextSchoolDay(cal: SchoolCalendar, d: String, step: Long = 1): String? = date(d)?.let { cal.nextSchoolDay(it, step)?.toString() }
}

val EVENT_CATEGORIES = linkedMapOf("school" to "School", "sports" to "Sports", "clubs" to "Clubs", "community" to "Community", "holidays" to "Holidays")
val KIND_LABEL = linkedMapOf("test" to "Test", "quiz" to "Quiz", "assignment" to "Assignment", "project" to "Project")
