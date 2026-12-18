package app.mhstoday.watch

import app.mhstoday.watch.data.DayTimeline
import app.mhstoday.watch.data.Snapshot
import app.mhstoday.watch.logic.Bell
import app.mhstoday.watch.logic.SchoolCalendar
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.GZIPInputStream

/** The tile and complication timelines: no gaps (a gap shows as a blank tile), and they reach days ahead. */
class DayTimelineTest {
    private val fixture: JSONObject = javaClass.classLoader!!.getResourceAsStream("fixture.json.gz")!!.use {
        JSONObject(GZIPInputStream(it).bufferedReader().readText())
    }
    private val calendar = SchoolCalendar.fromJson(fixture.getString("tz"), fixture.getJSONObject("calendar"))
    private val classes = Bell.classesFromJson(fixture.getJSONObject("classSets").getJSONObject("student"))
    private val zone = ZoneId.of("America/Chicago")

    private fun at(date: String, hh: Int, mm: Int) = LocalDate.parse(date).atTime(hh, mm, 17).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun noGapsAndThreeDaysAhead() {
        // a school day morning, a weekend night, the evening before a day off, and just before midnight
        for (now in listOf(at("2026-12-17", 10, 3), at("2026-12-19", 22, 0), at("2026-12-22", 15, 30), at("2027-01-14", 23, 59))) {
            val day = DayTimeline.today(Snapshot(calendar = calendar, classes = classes), nowMs = now)!!
            val e = day.entries
            assertNull("the first entry holds from now", e.first().startMs)
            assertNull("the last entry holds for good", e.last().endMs)
            for (i in 0 until e.size - 1) {
                assertEquals("entry $i ends where the next starts", e[i].endMs, e[i + 1].startMs)
                assertTrue("entries go forward", i == 0 || e[i].startMs!! < e[i].endMs!!)
            }
            // it reaches the start of the day after tomorrow
            val dayAfter = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), zone).plusDays(2)
            assertTrue(e.any { it.state.now.date == dayAfter })
            assertTrue(day.midnightMs > now)
        }
    }

    @Test
    fun shortTextsUseClassNamesNotFullTitles() {
        val day = DayTimeline.today(Snapshot(calendar = calendar, classes = classes), nowMs = at("2026-12-17", 10, 3))!!
        val st = day.entries.first().state
        assertEquals("Hour 3 – Algebra II", st.title) // Day A: Hour 3 is Pink, Hour 4 Green
        assertEquals("Next: US History · 10:56 AM", st.nextShort)
        assertEquals("Next: Hour 4 (+ Lunch) – US History at 10:56 AM", st.next)
    }
}
