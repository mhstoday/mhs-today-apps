import XCTest
@testable import MhsCore

/// The app must say exactly what the site says. fixture.json holds the answers of MHS Today's own JavaScript
/// (calendar.js, bellSchedule.js, simple.js) for every day of a school year at many times of day, with three sets
/// of classes (made by ../../tools/make-fixture.js; the same file the Kotlin tests use).
final class SchoolLogicTests: XCTestCase {
    func testMatchesTheSiteForEveryCase() throws {
        let url = Bundle.module.url(forResource: "fixture", withExtension: "json")!
        let fixture = try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as! [String: Any]
        let calendar = SchoolCalendar.from(tz: fixture["tz"] as! String, calendar: fixture["calendar"] as! [String: Any])
        let sets = fixture["classSets"] as! [String: Any]
        var modes: [String: SimpleMode] = [:]
        for (k, v) in sets { modes[k] = SimpleMode(calendar: calendar, classes: Bell.classes(from: v)) }
        let cases = fixture["cases"] as! [[String: Any]]
        var checked = 0
        for (i, c) in cases.enumerated() {
            let date = CalDate(c["date"] as? String)!
            let minutes = (c["minutes"] as! NSNumber).doubleValue
            let where_ = "case \(i): \(c["set"]!) \(date) at \(minutes)"
            let st = modes[c["set"] as! String]!.state(SchoolNow(date: date, minutes: minutes))
            XCTAssertEqual(c["schoolDay"] as? Bool, st.day.schoolDay, "\(where_) schoolDay")
            XCTAssertEqual(c["dayLetter"] as? String, st.day.dayLetter.map { String($0) }, "\(where_) dayLetter")
            XCTAssertEqual(c["scheduleType"] as? String, st.day.scheduleType, "\(where_) scheduleType")
            XCTAssertEqual(c["title"] as? String, st.title, "\(where_) title")
            XCTAssertEqual(c["leftLabel"] as? String, st.leftLabel, "\(where_) leftLabel")
            if let l = c["left"] as? NSNumber { XCTAssertEqual(l.doubleValue, st.left ?? .nan, accuracy: 1e-9, "\(where_) left") }
            else { XCTAssertNil(st.left, "\(where_) left") }
            // on days off the app adds "Back Monday · Day C", which the site doesn't show
            if st.day.schoolDay { XCTAssertEqual((c["next"] as? String).flatMap { $0.isEmpty ? nil : $0 }, st.next, "\(where_) next") }
            if let rows = c["rows"] as? [String] { XCTAssertEqual(rows, st.schedule.map { $0.name }, "\(where_) rows") }
            checked += 1
        }
        XCTAssertEqual(cases.count, checked)
        XCTAssertGreaterThan(checked, 20_000)
    }

    func testCountdownAndMinutesReadLikeTheSite() {
        XCTAssertEqual(SimpleMode.countdown(50.45), "50:27")
        XCTAssertEqual(SimpleMode.countdown(65.15), "1:05:09")
        XCTAssertEqual(SimpleMode.countdown(-1), "0:00")
        XCTAssertEqual(SimpleMode.minutesText(0.01), "1 min")
        XCTAssertEqual(SimpleMode.minutesText(50.45), "51 min")
        XCTAssertEqual(SimpleMode.minutesText(64.2), "1 h 5 min")
        XCTAssertEqual(Bell.formatTime("13:43"), "1:43 PM")
        XCTAssertEqual(Bell.formatTime("00:05"), "12:05 AM")
    }

    func testSchoolClockUsesTheSchoolTimeZone() {
        // 2026-12-17 15:30:30 UTC is 9:30:30 AM in Chicago
        let now = SimpleMode.schoolNow(tz: "America/Chicago", now: Date(timeIntervalSince1970: 1_797_521_430))
        XCTAssertEqual(now.date, CalDate(year: 2026, month: 12, day: 17))
        XCTAssertEqual(now.minutes, 9 * 60 + 30 + 0.5, accuracy: 1e-9)
    }

    func testDates() {
        let d = CalDate(year: 2026, month: 12, day: 19)
        XCTAssertEqual(d.description, "2026-12-19")
        XCTAssertEqual(d.weekday, 6) // Saturday
        XCTAssertEqual(d.plusDays(2).description, "2026-12-21")
        XCTAssertEqual(CalDate("2027-02-29")?.description, "2027-03-01") // not validated like Java's: the calendar never sends one
        XCTAssertEqual(CalDate(year: 1970, month: 1, day: 1).epochDay, 0)
    }

    func testTokenCleaning() {
        let tok = String(repeating: "a1B-", count: 11) // 44 chars
        XCTAssertEqual(Api.cleanToken("__Host-mhs_sid=\(tok); other=1"), tok)
        XCTAssertEqual(Api.cleanToken("  \"\(tok)\" "), tok)
        XCTAssertNil(Api.cleanToken("short"))
    }

    func testTimelineStartsNowAndCoversDays() throws {
        let url = Bundle.module.url(forResource: "fixture", withExtension: "json")!
        let fixture = try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as! [String: Any]
        let calendar = SchoolCalendar.from(tz: "America/Chicago", calendar: fixture["calendar"] as! [String: Any])
        // 2026-12-17 (Thursday) 9:30 AM Chicago = 15:30 UTC
        let now = Date(timeIntervalSince1970: 1_797_521_400)
        let tl = DayTimeline.build(calendar: calendar, classes: [:], now: now)
        XCTAssertNil(tl.entries[0].start)
        XCTAssertNotNil(tl.entries[0].until)
        XCTAssertEqual(tl.entries[0].state.title, "Hour 2")
        XCTAssertGreaterThan(tl.entries.count, 10)
        // each entry ends where the next one starts
        for i in 0..<(tl.entries.count - 1) { XCTAssertEqual(tl.entries[i].end, tl.entries[i + 1].start) }
    }

    func testUpcomingIsTheNextSchoolDayWithItsBlocks() throws {
        let url = Bundle.module.url(forResource: "fixture", withExtension: "json")!
        let fixture = try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as! [String: Any]
        let calendar = SchoolCalendar.from(tz: "America/Chicago", calendar: fixture["calendar"] as! [String: Any])
        let mode = SimpleMode(calendar: calendar, classes: [:])
        // a Saturday: back Monday, two days away, nothing marked now or done
        let up = try XCTUnwrap(mode.upcoming(after: CalDate("2026-12-19")!))
        XCTAssertEqual(up.day.date, CalDate("2026-12-21")!)
        XCTAssertEqual(up.when, "Monday")
        XCTAssertEqual(up.daysAway, 2)
        XCTAssertFalse(up.rows.isEmpty)
        XCTAssertFalse(up.rows.contains { $0.now || $0.done })
        XCTAssertNil(up.first?.lunch)
        XCTAssertEqual(mode.upcoming(after: CalDate("2026-12-20")!)?.when, "Tomorrow")
        // five weekdays, never a weekend, starting today when today is a weekday
        let week = mode.weekdays(from: CalDate("2026-12-19")!)
        XCTAssertEqual(week.count, 5)
        XCTAssertEqual(week.first?.day.date, CalDate("2026-12-21")!)
        XCTAssertFalse(week.contains { $0.day.date.isWeekend })
        XCTAssertEqual(mode.weekdays(from: CalDate("2026-12-17")!).first?.day.date, CalDate("2026-12-17")!)
    }
}
