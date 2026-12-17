package app.mhstoday.watch.data

import app.mhstoday.watch.logic.Bell
import app.mhstoday.watch.logic.SchoolNow
import app.mhstoday.watch.logic.SimpleMode
import app.mhstoday.watch.logic.SimpleState
import java.time.LocalDate
import java.time.ZoneId

/**
 * Simple mode for the rest of today, one entry per bell, worked out ahead from the saved calendar.
 * Tiles and complications can't tick, so they get this list and the watch swaps entries by itself.
 */
object DayTimeline {
    /** [state] holds from [startMs] (null: now) to [endMs] (null: midnight); [untilMs] is when its countdown ends. */
    data class Entry(val startMs: Long?, val endMs: Long?, val state: SimpleState, val untilMs: Long?)

    data class Day(val mode: SimpleMode, val entries: List<Entry>, val midnightMs: Long)

    fun today(snap: Snapshot, nowMs: Long = System.currentTimeMillis()): Day? {
        val calendar = snap.calendar ?: return null
        val mode = SimpleMode(calendar, snap.classes, snap.options.h24)
        val zone = try { ZoneId.of(calendar.tz) } catch (_: Exception) { ZoneId.of("America/Chicago") }
        val now = SimpleMode.schoolNow(calendar.tz, snap.offsetMs, nowMs)
        val toMs = { m: Double -> epochMs(now.date, m, zone) - snap.offsetMs }
        val start = Math.floor(now.minutes)
        val marks = sortedSetOf(start)
        val day = calendar.dayInfo(now.date)
        if (day.schoolDay) for (r in mode.schedule(day, now, null)) {
            marks += Bell.toMinutes(r.start).toDouble(); marks += Bell.toMinutes(r.end).toDouble()
        }
        val times = marks.filter { it >= start && it < 24 * 60 }
        val entries = times.mapIndexed { i, m ->
            val st = mode.state(SchoolNow(now.date, m))
            Entry(if (i == 0) null else toMs(m), times.getOrNull(i + 1)?.let(toMs), st, st.left?.let { toMs(m + it) })
        }
        return Day(mode, entries, toMs(24 * 60.0))
    }

    private fun epochMs(date: LocalDate, minutes: Double, zone: ZoneId): Long =
        date.atStartOfDay(zone).plusSeconds(Math.round(minutes * 60)).toInstant().toEpochMilli()
}
