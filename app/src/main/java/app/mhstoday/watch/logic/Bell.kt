package app.mhstoday.watch.logic

import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// A port of MHS Today's public/js/bellSchedule.js: the bell schedules, the color-block rotation and
// lunches. One Bell per school calendar, because the calendar's custom schedules (MukReady…) sit next
// to the built-in ones, as MHSBell.useCustom does on the site.

/** One of your classes, from /api/classes: { name, teacher?, room?, lunch? }. */
data class SchoolClass(val name: String, val teacher: String = "", val room: String = "", val lunch: String? = null)

sealed class Current {
    data class BeforeSchool(val next: Period, val minutesUntil: Double) : Current()
    data class InClass(val period: Period, val minutesLeft: Double, val next: Period?) : Current()
    data class Passing(val next: Period, val minutesUntil: Double) : Current()
    data object AfterSchool : Current()
}

class Bell(calendar: SchoolCalendar?) {
    val schedules: Map<String, List<Period>>
    val lunches: Map<String, Map<String, TimeRange>>
    private val labels: Map<String, String>

    init {
        val s = LinkedHashMap(BUILT_IN)
        val l = LinkedHashMap(BUILT_IN_LUNCHES)
        val names = HashMap(BUILT_IN_NAMES)
        for ((key, t) in calendar?.customTypes.orEmpty()) {
            if (key in BUILT_IN || t.periods.isEmpty()) continue
            s[key] = t.periods
            names[key] = t.label
            val h4 = t.periods.firstOrNull { it.lunch } ?: t.periods.firstOrNull { it.hour == LUNCH_HOUR }
            val shift = if (h4 != null) toMinutes(h4.start) - toMinutes(BUILT_IN.getValue("daily")[LUNCH_HOUR - 1].start) else 0
            val daily = BUILT_IN_LUNCHES.getValue("daily")
            l[key] = LUNCH_NAMES.associateWith { name ->
                t.lunches[name] ?: TimeRange(
                    fromMinutes((toMinutes(daily.getValue(name).start) + shift).toDouble()),
                    fromMinutes((toMinutes(daily.getValue(name).end) + shift).toDouble()),
                )
            }
        }
        schedules = s
        lunches = l
        labels = names
    }

    fun periods(scheduleKey: String): List<Period> = schedules[scheduleKey] ?: schedules.getValue("daily")

    /** 'advisory' -> 'Advisory', 'x-mukready-day' -> 'MukReady Day' */
    fun scheduleName(key: String): String = labels[key] ?: "Regular"

    fun getCurrentPeriod(scheduleKey: String, minutes: Double): Current {
        val periods = periods(scheduleKey)
        for ((i, p) in periods.withIndex()) {
            val start = toMinutes(p.start); val end = toMinutes(p.end)
            if (minutes >= start && minutes < end) return Current.InClass(p, end - minutes, periods.getOrNull(i + 1))
        }
        val first = toMinutes(periods[0].start)
        if (minutes < first) return Current.BeforeSchool(periods[0], first - minutes)
        val next = periods.firstOrNull { toMinutes(it.start) > minutes }
        return if (next != null) Current.Passing(next, toMinutes(next.start) - minutes) else Current.AfterSchool
    }

    fun lunchTimes(scheduleKey: String, lunch: String?): TimeRange? {
        val day = lunches[scheduleKey] ?: lunches.getValue("daily")
        return if (lunch in LUNCH_NAMES) day[lunch] else null
    }

    /** Minutes left of that lunch when [minutes] is inside it, else null. */
    fun atLunch(scheduleKey: String, lunch: String?, minutes: Double): Double? {
        val t = lunchTimes(scheduleKey, lunch) ?: return null
        val start = toMinutes(t.start); val end = toMinutes(t.end)
        return if (minutes >= start && minutes < end) end - minutes else null
    }

    /** Lunch is in Hour 4 as a rule; a custom schedule can mark another period with `lunch: true`. */
    fun isLunchPeriod(scheduleKey: String, p: Period?): Boolean {
        if (p == null) return false
        val marked = periods(scheduleKey).firstOrNull { it.lunch }
        return if (marked != null) p == marked || (p.start == marked.start && p.end == marked.end) else p.hour == LUNCH_HOUR
    }

    companion object {
        const val LUNCH_HOUR = 4
        const val ADVISORY = "advisory"
        val LUNCH_NAMES = listOf("A", "B", "C")
        val BLOCK_KEYS = listOf("yellow", "red", "pink", "green", "orange", "purple", "silver", "blue")

        /** The color of each block, for a little dot next to a class. */
        val BLOCK_COLORS = mapOf(
            "yellow" to 0xFFFFE14D, "red" to 0xFFC62828, "pink" to 0xFFC2189B, "green" to 0xFF15803D,
            "orange" to 0xFFC2410C, "purple" to 0xFFC7A6FF, "silver" to 0xFF6B7280, "blue" to 0xFF2F6FBF,
        )

        // ROTATION[letter][hour - 1] = block
        val ROTATION = mapOf(
            'A' to listOf("yellow", "red", "pink", "green", "purple", "silver"),
            'B' to listOf("blue", "red", "pink", "orange", "green", "silver"),
            'C' to listOf("yellow", "blue", "pink", "orange", "purple", "green"),
            'D' to listOf("yellow", "red", "blue", "orange", "purple", "silver"),
        )

        private val BUILT_IN: Map<String, List<Period>> = mapOf(
            "daily" to listOf(
                Period("Hour 1", "07:30", "08:32", hour = 1),
                Period("Hour 2", "08:37", "09:39", hour = 2),
                Period("Hour 3", "09:44", "10:51", hour = 3, note = Period.Note("MTV & Announcements", "09:44", "09:49")),
                Period("Hour 4 (+ Lunch)", "10:56", "12:31", hour = 4),
                Period("Hour 5", "12:36", "13:38", hour = 5),
                Period("Hour 6", "13:43", "14:45", hour = 6),
            ),
            "advisory" to listOf(
                Period("Hour 1", "07:30", "08:27", hour = 1),
                Period("Hour 2", "08:32", "09:29", hour = 2),
                Period("Hour 3", "09:34", "10:31", hour = 3),
                Period("Advisory", "10:36", "11:06", advisory = true),
                Period("Hour 4 (+ Lunch)", "11:11", "12:41", hour = 4),
                Period("Hour 5", "12:46", "13:43", hour = 5),
                Period("Hour 6", "13:48", "14:45", hour = 6),
            ),
            "early_release" to listOf(
                Period("Hour 1", "07:30", "08:13", hour = 1),
                Period("Hour 2", "08:18", "09:01", hour = 2),
                Period("Hour 3", "09:06", "09:49", hour = 3),
                Period("Hour 4 (+ Lunch)", "09:54", "11:09", hour = 4),
                Period("Hour 5", "11:14", "11:57", hour = 5),
                Period("Hour 6", "12:02", "12:45", hour = 6),
            ),
        )
        private val BUILT_IN_NAMES = mapOf("daily" to "Regular", "advisory" to "Advisory", "early_release" to "Early release")
        private val BUILT_IN_LUNCHES: Map<String, Map<String, TimeRange>> = mapOf(
            "daily" to mapOf("A" to TimeRange("10:56", "11:21"), "B" to TimeRange("11:31", "11:56"), "C" to TimeRange("12:06", "12:31")),
            "advisory" to mapOf("A" to TimeRange("11:11", "11:36"), "B" to TimeRange("11:41", "12:06"), "C" to TimeRange("12:16", "12:41")),
            "early_release" to mapOf("A" to TimeRange("09:54", "10:19"), "B" to TimeRange("10:19", "10:44"), "C" to TimeRange("10:44", "11:09")),
        )

        fun blockFor(letter: Char?, hour: Int?): String? =
            if (letter == null || hour == null) null else ROTATION[letter]?.getOrNull(hour - 1)

        /** Which color block (or "advisory") a period is for on that day letter, or null when it isn't a class. */
        fun periodBlock(p: Period?, letter: Char?): String? {
            if (p == null) return null
            if (p.block != null && p.block in BLOCK_KEYS) return p.block
            return if (p.advisory) ADVISORY else blockFor(letter, p.hour)
        }

        fun classFor(classes: Map<String, SchoolClass>, letter: Char?, p: Period?): SchoolClass? =
            periodBlock(p, letter)?.let { classes[it] }

        fun lunchFor(classes: Map<String, SchoolClass>, letter: Char?): String? {
            val c = blockFor(letter, LUNCH_HOUR)?.let { classes[it] } ?: return null
            return c.lunch?.takeIf { it in LUNCH_NAMES }
        }

        private val OUT_OF_SCHOOL = Regex("""\b(early\s*release|late\s*(arrival|start)|release\s*time|work\s*release)\b""", RegexOption.IGNORE_CASE)

        /** A "class" that means you're not at school then: Early Release, Late Arrival (from Infinite Campus). */
        fun outOfSchool(c: SchoolClass?): Boolean = c != null && OUT_OF_SCHOOL.containsMatchIn(c.name)

        fun toMinutes(hhmm: String): Int {
            val (h, m) = hhmm.split(":").map { it.toInt() }
            return h * 60 + m
        }

        fun fromMinutes(n: Double): String {
            val m = max(0, min(23 * 60 + 59, n.roundToInt()))
            return "%02d:%02d".format(m / 60, m % 60)
        }

        /** '13:43' -> '1:43 PM' */
        fun formatTime(hhmm: String): String {
            val (h, m) = hhmm.split(":").map { it.toInt() }
            return "${if (h % 12 == 0) 12 else h % 12}:${m.toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}"
        }

        /** /api/classes: { block: { name, teacher, room, lunch } } */
        fun classesFromJson(o: JSONObject?): Map<String, SchoolClass> {
            if (o == null) return emptyMap()
            val out = HashMap<String, SchoolClass>()
            for (k in o.keys()) {
                val c = o.optJSONObject(k) ?: continue
                val name = c.optString("name")
                if (name.isEmpty()) continue
                out[k] = SchoolClass(
                    name = name,
                    teacher = c.optString("teacher"),
                    room = c.optString("room"),
                    lunch = if (c.isNull("lunch")) null else c.optString("lunch").takeIf { it in LUNCH_NAMES },
                )
            }
            return out
        }

    }
}
