package app.mhstoday.watch.logic

import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate

// A port of MHS Today's public/js/calendar.js: day letters, days off and which bell schedule a day
// uses, worked out from the school calendar that /api/calendar returns. Kept as close to the
// JavaScript as possible so the watch and the site always agree (see SchoolLogicTest).

data class LetterFix(val date: LocalDate, val letter: Char)

data class TimeRange(val start: String, val end: String)

/** One period of a bell schedule. [hour] is 1-6, [advisory] marks an advisory period, both unset = not a class. */
data class Period(
    val label: String,
    val start: String,
    val end: String,
    val hour: Int? = null,
    val advisory: Boolean = false,
    val block: String? = null,
    val lunch: Boolean = false,
    val info: String? = null,
    val note: Note? = null,
) {
    data class Note(val text: String, val start: String, val end: String)
}

data class CustomType(val label: String, val periods: List<Period>, val lunches: Map<String, TimeRange>)

data class DayInfo(
    val date: LocalDate,
    val schoolDay: Boolean,
    val reason: String?, // "weekend" | "no-school" | null
    val label: String,
    val dayLetter: Char?,
    val scheduleType: String,
)

class SchoolCalendar(
    val tz: String,
    private val letterFixes: List<LetterFix>,
    private val noSchool: Map<String, String>,
    private val types: Map<String, String>,
    private val weekdayTypes: Map<String, String>,
    val customTypes: Map<String, CustomType>,
) {
    private val letterCache = HashMap<Long, Char?>()

    private fun isSchoolDay(d: LocalDate): Boolean =
        d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY && !noSchool.containsKey(d.toString())

    fun letterFor(d: LocalDate): Char? = letterCache.getOrPut(d.toEpochDay()) { countLetter(d) }

    private fun countLetter(d: LocalDate): Char? {
        if (letterFixes.isEmpty()) return null
        // the last fix on or before this day; before the first one, count back from the first
        var fix = letterFixes[0]
        for (f in letterFixes) if (!f.date.isAfter(d)) fix = f else break
        val base = LETTERS.indexOf(fix.letter)
        if (base < 0) return null
        val target = d.toEpochDay()
        val anchor = fix.date.toEpochDay()
        if (Math.abs(target - anchor) > MAX_SPAN_DAYS) return null
        var n = 0
        if (target >= anchor) {
            var t = anchor
            while (t < target) { if (isSchoolDay(LocalDate.ofEpochDay(t))) n++; t++ }
        } else {
            var t = target
            while (t < anchor) { if (isSchoolDay(LocalDate.ofEpochDay(t))) n--; t++ }
        }
        return LETTERS[(((base + n) % 4) + 4) % 4]
    }

    fun dayInfo(d: LocalDate): DayInfo {
        val key = d.toString()
        if (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) {
            return DayInfo(d, false, "weekend", "", null, "daily")
        }
        if (noSchool.containsKey(key)) return DayInfo(d, false, "no-school", noSchool[key] ?: "", null, "daily")
        val dow = d.dayOfWeek.value.toString() // 1 = Monday, as in the JavaScript (getUTCDay)
        val type = types[key] ?: weekdayTypes[dow] ?: "daily"
        return DayInfo(d, true, null, "", letterFor(d), type)
    }

    /** The nearest school day after (step 1) or before (step -1) [d], within about a year. */
    fun nextSchoolDay(d: LocalDate, step: Long = 1): LocalDate? {
        var t = d
        repeat(400) {
            t = t.plusDays(step)
            if (isSchoolDay(t)) return t
        }
        return null
    }

    companion object {
        val LETTERS = listOf('A', 'B', 'C', 'D')
        private const val MAX_SPAN_DAYS = 1500

        /** Reads the `calendar` object of /api/calendar (plus its `tz`). Anything malformed is skipped. */
        fun fromJson(tz: String, cal: JSONObject): SchoolCalendar {
            val fixes = mutableListOf<LetterFix>()
            cal.optJSONArray("letterFixes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val date = parseDate(f.optString("date")) ?: continue
                    val letter = f.optString("letter").singleOrNull()?.takeIf { it in LETTERS } ?: continue
                    fixes += LetterFix(date, letter)
                }
            }
            if (fixes.isEmpty()) { // a calendar from before the list: its one anchor
                val date = parseDate(cal.optString("anchorDate"))
                val letter = cal.optString("anchorLetter", "A").singleOrNull()?.takeIf { it in LETTERS }
                if (date != null && letter != null) fixes += LetterFix(date, letter)
            }
            fixes.sortBy { it.date }
            val custom = LinkedHashMap<String, CustomType>()
            cal.optJSONObject("customTypes")?.let { ct ->
                for (k in ct.keys()) {
                    val t = ct.optJSONObject(k) ?: continue
                    val periods = parsePeriods(t.optJSONArray("periods"))
                    if (periods.isEmpty()) continue
                    custom[k] = CustomType(t.optString("label", k), periods, parseLunches(t.optJSONObject("lunches")))
                }
            }
            return SchoolCalendar(
                tz = tz,
                letterFixes = fixes,
                noSchool = stringMap(cal.optJSONObject("noSchool")),
                types = stringMap(cal.optJSONObject("types")),
                weekdayTypes = stringMap(cal.optJSONObject("weekdayTypes")),
                customTypes = custom,
            )
        }

        fun parseDate(s: String?): LocalDate? =
            if (s == null || !Regex("""\d{4}-\d{2}-\d{2}""").matches(s)) null
            else try { LocalDate.parse(s) } catch (_: Exception) { null }

        private fun stringMap(o: JSONObject?): Map<String, String> {
            if (o == null) return emptyMap()
            val out = HashMap<String, String>()
            for (k in o.keys()) out[k] = if (o.isNull(k)) "" else o.optString(k)
            return out
        }

        private val TIME = Regex("""([01]\d|2[0-3]):[0-5]\d""")

        fun parsePeriods(arr: org.json.JSONArray?): List<Period> {
            if (arr == null) return emptyList()
            val out = ArrayList<Period>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val start = p.optString("start"); val end = p.optString("end")
                if (!TIME.matches(start) || !TIME.matches(end)) continue
                val rawHour = if (p.has("hour") && !p.isNull("hour")) p.get("hour") else null
                val hour = (rawHour as? Number)?.toInt()?.takeIf { it in 1..6 }
                val advisory = rawHour == "advisory"
                out += Period(
                    label = p.optString("label"),
                    start = start,
                    end = end,
                    hour = hour,
                    advisory = advisory,
                    block = p.optString("block").takeIf { it in Bell.BLOCK_KEYS },
                    lunch = p.optBoolean("lunch", false),
                    info = p.optString("info").takeIf { it.isNotEmpty() },
                )
            }
            return out
        }

        private fun parseLunches(o: JSONObject?): Map<String, TimeRange> {
            if (o == null) return emptyMap()
            val out = HashMap<String, TimeRange>()
            for (l in Bell.LUNCH_NAMES) {
                val t = o.optJSONObject(l) ?: continue
                val s = t.optString("start"); val e = t.optString("end")
                if (TIME.matches(s) && TIME.matches(e)) out[l] = TimeRange(s, e)
            }
            return out
        }
    }
}
