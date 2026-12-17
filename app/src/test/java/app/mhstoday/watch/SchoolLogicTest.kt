package app.mhstoday.watch

import app.mhstoday.watch.logic.Bell
import app.mhstoday.watch.logic.SchoolCalendar
import app.mhstoday.watch.logic.SchoolNow
import app.mhstoday.watch.logic.SimpleMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.zip.GZIPInputStream

/**
 * The watch must say exactly what the site says. fixture.json.gz holds the answers of MHS Today's own
 * JavaScript (calendar.js, bellSchedule.js, simple.js) for every day of a school year at many times of
 * day, with three sets of classes; tools/make-fixture.js makes it from the live calendar.
 */
class SchoolLogicTest {
    private val fixture: JSONObject = javaClass.classLoader!!.getResourceAsStream("fixture.json.gz")!!.use {
        JSONObject(GZIPInputStream(it).bufferedReader().readText())
    }

    @Test
    fun matchesTheSiteForEveryCase() {
        val calendar = SchoolCalendar.fromJson(fixture.getString("tz"), fixture.getJSONObject("calendar"))
        val sets = fixture.getJSONObject("classSets")
        val modes = sets.keys().asSequence().associateWith { SimpleMode(calendar, Bell.classesFromJson(sets.getJSONObject(it))) }
        val cases = fixture.getJSONArray("cases")
        var checked = 0
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val where = "case $i: ${c.getString("set")} ${c.getString("date")} at ${c.getDouble("minutes")}"
            val st = modes.getValue(c.getString("set")).state(SchoolNow(LocalDate.parse(c.getString("date")), c.getDouble("minutes")))
            assertEquals("$where schoolDay", c.getBoolean("schoolDay"), st.day.schoolDay)
            assertEquals("$where dayLetter", c.optString("dayLetter").ifEmpty { null }, st.day.dayLetter?.toString())
            assertEquals("$where scheduleType", c.getString("scheduleType"), st.day.scheduleType)
            assertEquals("$where title", c.getString("title"), st.title)
            assertEquals("$where leftLabel", c.getString("leftLabel"), st.leftLabel)
            if (c.isNull("left")) assertEquals("$where left", null, st.left)
            else assertEquals("$where left", c.getDouble("left"), st.left!!, 1e-9)
            // on days off the watch adds "Back Monday · Day C", which the site doesn't show
            if (st.day.schoolDay) assertEquals("$where next", c.optString("next").ifEmpty { null }, st.next)
            c.optJSONArray("rows")?.let { rows ->
                assertEquals("$where rows", (0 until rows.length()).map { rows.getString(it) }, st.schedule.map { it.name })
            }
            checked++
        }
        assertEquals(cases.length(), checked)
    }

    @Test
    fun countdownAndMinutesReadLikeTheSite() {
        assertEquals("50:27", SimpleMode.countdown(50.45))
        assertEquals("1:05:09", SimpleMode.countdown(65.15))
        assertEquals("0:00", SimpleMode.countdown(-1.0))
        assertEquals("1 min", SimpleMode.minutesText(0.01))
        assertEquals("51 min", SimpleMode.minutesText(50.45))
        assertEquals("1 h 5 min", SimpleMode.minutesText(64.2))
        assertEquals("1:43 PM", Bell.formatTime("13:43"))
        assertEquals("12:05 AM", Bell.formatTime("00:05"))
    }

    @Test
    fun schoolClockUsesTheSchoolTimeZone() {
        // 2026-12-17 15:30:30 UTC is 9:30:30 AM in Chicago
        val now = SimpleMode.schoolNow("America/Chicago", 0, 1797521430000L)
        assertEquals(LocalDate.parse("2026-12-17"), now.date)
        assertEquals(9 * 60 + 30 + 0.5, now.minutes, 1e-9)
    }
}
