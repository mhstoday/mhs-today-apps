package app.mhstoday.shared

import java.time.LocalDate
import java.time.ZoneId

/**
 * Simple mode from now on, one entry per bell, worked out ahead from the saved calendar. Tiles,
 * complications and home-screen widgets can't tick, so they get this list and the watch swaps entries by itself. It covers
 * [DAYS] days, so a tile or watch face that isn't asked again at midnight (the watch decides when)
 * still moves on to the next day instead of showing yesterday, or nothing.
 */
object DayTimeline {
    const val DAYS = 3

    /** [state] holds from [startMs] (null: now) to [endMs] (null: for good); [untilMs] is when its countdown ends. */
    data class Entry(val startMs: Long?, val endMs: Long?, val state: SimpleState, val untilMs: Long?)

    /** [midnightMs]: the end of today, when it's worth asking for a fresh timeline. */
    data class Day(val mode: SimpleMode, val entries: List<Entry>, val midnightMs: Long, val zone: ZoneId)

    /**
     * The timeline from [nowMs] for someone with [classes] (empty: the school's schedule). [offsetMs]
     * corrects the device's clock (0 to trust it); [h24] writes times on a 24-hour clock.
     */
    fun build(
        calendar: SchoolCalendar,
        classes: Map<String, SchoolClass>,
        offsetMs: Long = 0,
        h24: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        days: Int = DAYS,
    ): Day {
        val mode = SimpleMode(calendar, classes, h24)
        val zone = try { ZoneId.of(calendar.tz) } catch (_: Exception) { ZoneId.of("America/Chicago") }
        val now = SimpleMode.schoolNow(calendar.tz, offsetMs, nowMs)
        // (date, minutes) of every bell from now on, day by day
        val marks = ArrayList<Pair<LocalDate, Double>>()
        for (d in 0 until days) {
            val date = now.date.plusDays(d.toLong())
            val start = if (d == 0) Math.floor(now.minutes) else 0.0
            val day = calendar.dayInfo(date)
            val times = sortedSetOf(start)
            if (day.schoolDay) for (r in mode.schedule(day, SchoolNow(date, start), null)) {
                times += Bell.toMinutes(r.start).toDouble(); times += Bell.toMinutes(r.end).toDouble()
            }
            for (m in times) if (m >= start && m < 24 * 60) marks += date to m
        }
        val toMs = { date: LocalDate, m: Double -> epochMs(date, m, zone) - offsetMs }
        val entries = marks.mapIndexed { i, (date, m) ->
            val st = mode.state(SchoolNow(date, m))
            val next = marks.getOrNull(i + 1)
            Entry(if (i == 0) null else toMs(date, m), next?.let { toMs(it.first, it.second) }, st, st.left?.let { toMs(date, m + it) })
        }
        return Day(mode, entries, toMs(now.date, 24 * 60.0), zone)
    }

    private fun epochMs(date: LocalDate, minutes: Double, zone: ZoneId): Long =
        date.atStartOfDay(zone).plusSeconds(Math.round(minutes * 60)).toInstant().toEpochMilli()
}
