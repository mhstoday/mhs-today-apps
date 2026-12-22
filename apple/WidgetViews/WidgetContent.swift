import SwiftUI
import MhsCore

/// One line of a schedule in a widget.
struct WidgetRow: Identifiable {
    let id: Int
    let time: String        // "10:56 AM"
    let end: String
    let name: String        // "Chemistry", "Hour 3", "B Lunch"
    let color: UInt32?
    let now: Bool, done: Bool
    let optionalLunch: Bool // a lunch that may not be yours (not signed in): small widgets leave these out
    /// "10:56": the small lists have no room for AM/PM
    var shortTime: String { time.replacingOccurrences(of: " AM", with: "").replacingOccurrences(of: " PM", with: "") }
}

/// One weekday of the week-ahead widget.
struct WidgetWeekDay: Identifiable {
    let id: Int
    let weekday: String     // "Mon"
    let dayNumber: Int
    let letter: Character?  // nil: no school
    let label: String       // "", "Early Release", "Winter Break"
    let today: Bool
}

/// When school is back, once today has no more of it.
struct WidgetBack {
    let when: String        // "Tomorrow", "Monday", "Mon, Jan 4"
    let weekday: String     // "Monday"
    let daysAway: Int
    let letter: Character?
    let scheduleName: String
    let firstName: String?, firstTime: String?
    let firstColor: UInt32?
}

/// Everything the home screen widgets draw at one moment, worked out from the saved calendar. The views take this
/// (not the widget's environment), so the app can draw the same views in its debug gallery.
struct WidgetContent {
    var date: Date
    var empty = false
    var options = Options()
    var dateLine = ""           // "Mon, Dec 21"
    var dayLetter: Character?
    var scheduleName = ""
    var title = "", short = ""
    var leftLabel = ""
    var next: String?
    var until: Date?
    var progressFrom: Date?     // the block's start, when the countdown is a whole block's
    var blockColor: UInt32?
    /// there is still school today: a countdown shows. Otherwise the widgets show the next school day.
    var inSession = false
    var offTitle = ""           // "Weekend", "No school", "School's out"
    var offDetail = ""          // the day off's name: "Winter Break"
    var back: WidgetBack?
    var rows: [WidgetRow] = []  // today's blocks, or the next school day's
    var week: [WidgetWeekDay] = []

    var dayText: String { dayLetter.map { "Day \($0)" } ?? "" }

    /// `count` rows starting at the block you're in (or the next one), or the last `count`.
    func window(_ count: Int, compact: Bool) -> [WidgetRow] {
        let list = compact ? rows.filter { !$0.optionalLunch } : rows
        guard list.count > count else { return list }
        let from = list.firstIndex { !$0.done } ?? 0
        let start = max(0, min(from, list.count - count))
        return Array(list[start..<(start + count)])
    }

    static func make(_ e: DayTimeline.Entry, mode: SimpleMode, options: Options, now: Date) -> WidgetContent {
        let st = e.state, d = st.day.date
        var c = WidgetContent(date: e.start ?? now)
        c.options = options
        c.dateLine = "\(d.weekdayName.prefix(3)), \(CalDate.monthShort[d.ymd.month - 1]) \(d.ymd.day)"
        c.dayLetter = st.day.dayLetter
        c.scheduleName = st.scheduleName
        c.title = st.title
        c.short = st.className ?? st.short
        c.leftLabel = st.leftLabel
        c.next = st.nextShort
        c.until = e.until
        c.blockColor = st.block.flatMap { Bell.blockColors[$0] }
        c.inSession = st.day.schoolDay && e.until != nil
        if let m = e.moment(now: c.date, beforeSchoolLead: 24 * 3600), m.hasProgress { c.progressFrom = m.start }
        var rows = st.schedule
        if !c.inSession {
            c.offTitle = st.day.schoolDay ? "School's out" : st.short
            c.offDetail = st.day.label
            c.next = nil
            if let up = mode.upcoming(after: d) {
                let bd = up.day.date
                let when = up.daysAway < 7 ? up.when : "\(bd.weekdayName.prefix(3)), \(CalDate.monthShort[bd.ymd.month - 1]) \(bd.ymd.day)"
                let first = up.first
                c.back = WidgetBack(when: when, weekday: bd.weekdayName, daysAway: up.daysAway, letter: up.day.dayLetter,
                                    scheduleName: up.scheduleName, firstName: first.map(rowName), firstTime: first.map { mode.fmtTime($0.start) },
                                    firstColor: first?.block.flatMap { Bell.blockColors[$0] })
                rows = up.rows
            } else { rows = [] }
        }
        c.rows = rows.enumerated().map { i, r in
            WidgetRow(id: i, time: mode.fmtTime(r.start), end: mode.fmtTime(r.end), name: rowName(r),
                      color: r.block.flatMap { Bell.blockColors[$0] }, now: r.now, done: r.done,
                      optionalLunch: r.name.hasSuffix("if it's yours"))
        }
        c.week = mode.weekdays(from: d).enumerated().map { i, w in
            let wd = w.day.date
            let label = w.day.schoolDay ? (w.scheduleName == "Regular" ? "" : w.scheduleName) : (w.day.label.isEmpty ? "No school" : w.day.label)
            return WidgetWeekDay(id: i, weekday: String(wd.weekdayName.prefix(3)), dayNumber: wd.ymd.day, letter: w.day.dayLetter,
                                 label: label, today: wd == d)
        }
        return c
    }

    /// "Hour 3 – Chemistry" -> "Chemistry"; "Hour 3" stays; "B Lunch · if it's yours" -> "B Lunch"
    private static func rowName(_ r: ScheduleRow) -> String {
        if let cut = r.name.range(of: " – ") {
            let tail = String(r.name[cut.upperBound...])
            return tail == "out of school" ? r.name : tail
        }
        return r.name.replacingOccurrences(of: " · if it's yours", with: "")
    }

    /// Nothing saved yet.
    static func waiting(_ now: Date, options: Options) -> WidgetContent {
        var c = WidgetContent(date: now)
        c.empty = true; c.options = options
        return c
    }

    /// A real-looking school day, for the widget gallery before there is a saved calendar.
    static func sample(_ now: Date = .now) -> WidgetContent {
        var c = WidgetContent(date: now)
        c.dateLine = "Mon, Dec 21"; c.dayLetter = "C"; c.scheduleName = "Regular"
        c.title = "Hour 3 – Chemistry"; c.short = "Chemistry"; c.leftLabel = "left"
        c.next = "Next: Spanish 2 · 10:56 AM"
        c.until = now.addingTimeInterval(38 * 60); c.progressFrom = now.addingTimeInterval(-14 * 60)
        c.blockColor = Bell.blockColors["red"]; c.inSession = true
        let day: [(String, String, String, String)] = [
            ("7:30 AM", "8:22 AM", "English 10", "yellow"), ("8:28 AM", "9:20 AM", "Geometry", "green"),
            ("9:58 AM", "10:50 AM", "Chemistry", "red"), ("10:56 AM", "12:22 PM", "Spanish 2", "pink"),
            ("12:28 PM", "1:20 PM", "World History", "orange"), ("1:26 PM", "2:18 PM", "Band", "purple"),
        ]
        c.rows = day.enumerated().map { i, r in
            WidgetRow(id: i, time: r.0, end: r.1, name: r.2, color: Bell.blockColors[r.3], now: i == 2, done: i < 2, optionalLunch: false)
        }
        c.week = zip(["Mon", "Tue", "Wed", "Thu", "Fri"], ["C", "D", "A", "B", "C"]).enumerated().map { i, d in
            WidgetWeekDay(id: i, weekday: d.0, dayNumber: 21 + i, letter: d.1.first, label: "", today: i == 0)
        }
        return c
    }
}
