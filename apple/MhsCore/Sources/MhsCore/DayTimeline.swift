import Foundation

/// Simple mode from now on, one entry per bell, worked out ahead from the saved calendar (shared/DayTimeline.kt).
/// Widgets, complications and Live Activities can't tick or run code at each bell, so they get this list and the
/// system swaps entries by itself. It covers `days` days so a widget that isn't asked again at midnight still moves on.
public enum DayTimeline {
    public static let days = 3

    /// `state` holds from `start` (nil: now) to `end` (nil: for good); `until` is when its countdown ends.
    public struct Entry: Sendable {
        public let start: Date?, end: Date?
        public let state: SimpleState
        public let until: Date?
    }

    public struct Day: Sendable {
        public let mode: SimpleMode
        public let entries: [Entry]
        public let midnight: Date
    }

    public static func build(calendar: SchoolCalendar, classes: [String: SchoolClass], offsetMs: Int64 = 0, h24: Bool = false,
                             now: Date = Date(), days: Int = DayTimeline.days) -> Day {
        let mode = SimpleMode(calendar: calendar, classes: classes, h24: h24)
        let zone = TimeZone(identifier: calendar.tz) ?? TimeZone(identifier: "America/Chicago")!
        let nowS = SimpleMode.schoolNow(tz: calendar.tz, offsetMs: offsetMs, now: now)
        var marks: [(CalDate, Double)] = []
        for d in 0..<days {
            let date = nowS.date.plusDays(d)
            let start = d == 0 ? nowS.minutes.rounded(.down) : 0.0
            let day = calendar.dayInfo(date)
            var times: Set<Double> = [start]
            if day.schoolDay {
                for r in mode.schedule(day, SchoolNow(date: date, minutes: start), nil) {
                    times.insert(Double(Bell.toMinutes(r.start))); times.insert(Double(Bell.toMinutes(r.end)))
                }
            }
            for m in times.sorted() where m >= start && m < 24 * 60 { marks.append((date, m)) }
        }
        func toDate(_ date: CalDate, _ m: Double) -> Date { epoch(date, m, zone).addingTimeInterval(-Double(offsetMs) / 1000) }
        var entries: [Entry] = []
        for (i, (date, m)) in marks.enumerated() {
            let st = mode.state(SchoolNow(date: date, minutes: m))
            let next = i + 1 < marks.count ? marks[i + 1] : nil
            entries.append(Entry(start: i == 0 ? nil : toDate(date, m), end: next.map { toDate($0.0, $0.1) }, state: st,
                                 until: st.left.map { toDate(date, m + $0) }))
        }
        return Day(mode: mode, entries: entries, midnight: toDate(nowS.date.plusDays(1), 0))
    }

    private static func epoch(_ date: CalDate, _ minutes: Double, _ zone: TimeZone) -> Date {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = zone
        let v = date.ymd
        let midnight = cal.date(from: DateComponents(year: v.year, month: v.month, day: v.day))!
        return midnight.addingTimeInterval((minutes * 60).rounded())
    }
}
