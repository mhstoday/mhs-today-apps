import Foundation

// A port of the state() and paintSchedule() parts of MHS Today's public/js/pages/simple.js (and
// shared/SimpleMode.kt): the block you're in, the time left and what's next, worked out on the device from the
// saved calendar and your classes, so it keeps going with no connection.

/// The date and minutes since midnight (with fractions) in the school's time zone.
public struct SchoolNow: Hashable, Sendable {
    public var date: CalDate
    public var minutes: Double
    public init(date: CalDate, minutes: Double) { self.date = date; self.minutes = minutes }
}

public struct ScheduleRow: Hashable, Sendable {
    public var start: String, end: String, name: String
    public var note: String?
    public var lunch: String?
    public var block: String?
    public var now: Bool, done: Bool
}

public struct SimpleState: Sendable {
    public var now: SchoolNow
    public var day: DayInfo
    public var title: String
    public var left: Double?       // minutes
    public var leftLabel: String
    public var next: String?
    public var current: Period?
    public var block: String?      // the color of the class you're in, for the accent dot
    public var schedule: [ScheduleRow]
    public var scheduleName: String
    public var short: String       // for small spaces: "Chemistry", "Hr 3", "B Lunch", "Passing"
    public var nextShort: String?  // "Next: Spanish 2 · 10:56 AM"
    /// the class name alone ("Chemistry"), when you're in one with a name; else nil
    public var className: String?
}

/// The next school day and its blocks: what a widget shows once today has no more school.
public struct Upcoming: Sendable {
    public let day: DayInfo
    public let rows: [ScheduleRow]
    public let scheduleName: String
    public let when: String        // "Tomorrow", "Monday", "Monday, Jan 4"
    public let daysAway: Int
    /// The first block that isn't a lunch row: "Chemistry", with its start in `rows.first`.
    public var first: ScheduleRow? { rows.first { $0.lunch == nil } }
}

public struct SimpleMode {
    public let calendar: SchoolCalendar
    public let classes: [String: SchoolClass]
    public let h24: Bool
    private let bell: Bell

    public init(calendar: SchoolCalendar, classes: [String: SchoolClass], h24: Bool = false) {
        self.calendar = calendar; self.classes = classes; self.h24 = h24
        self.bell = Bell(calendar: calendar)
    }

    public func fmtTime(_ hhmm: String) -> String {
        guard h24 else { return Bell.formatTime(hhmm) }
        // "07:30" -> "7:30"
        let c = Array(hhmm)
        return c.count > 2 && c[0] == "0" && c[1].isNumber && c[2] == ":" ? String(hhmm.dropFirst()) : hhmm
    }

    private func periodName(_ day: DayInfo, _ p: Period) -> String {
        let c = Bell.classFor(classes, day.dayLetter, p)
        if Bell.outOfSchool(c) { return "\(p.label) – out of school" }
        if let c, !(p.advisory && c.name == "Advisory") { return "\(p.label) – \(c.name)" }
        return p.label
    }

    // your class's name, or "Hr 3" / "Advisory" / "Speaker 1" (a custom schedule's period)
    private func shortName(_ day: DayInfo, _ p: Period) -> String {
        if let c = Bell.classFor(classes, day.dayLetter, p), !Bell.outOfSchool(c), !(p.advisory && c.name == "Advisory") { return c.name }
        if p.label.hasPrefix("Hour "), let d = p.label.dropFirst(5).first, d.isNumber { return "Hr \(d)" }
        return p.label
    }

    private func noSchoolText(_ d: DayInfo) -> String {
        (d.reason == "weekend" ? "Weekend" : "No school") + (d.label.isEmpty ? "" : " – \(d.label)")
    }

    public func state(_ now: SchoolNow) -> SimpleState {
        let day = calendar.dayInfo(now.date)
        if !day.schoolDay {
            return SimpleState(now: now, day: day, title: noSchoolText(day), left: nil, leftLabel: "left", next: nextSchoolDayText(day),
                               current: nil, block: nil, schedule: [], scheduleName: "",
                               short: day.reason == "weekend" ? "Weekend" : "No school", nextShort: nextSchoolDayText(day), className: nil)
        }
        let cur = bell.currentPeriod(day.scheduleType, minutes: now.minutes)
        var lunch: String? = nil
        if case .inClass(let p, _, _) = cur, bell.isLunchPeriod(day.scheduleType, p) { lunch = Bell.lunchFor(classes, day.dayLetter) }
        let eating = lunch.flatMap { bell.atLunch(day.scheduleType, $0, minutes: now.minutes) }
        var title = "", left: Double? = nil, leftLabel = "left"
        var current: Period? = nil, next: Period? = nil, curLeft: Double? = nil
        switch cur {
        case .inClass(let p, let l, let n): current = p; next = n; curLeft = l
        case .passing(let n, _): next = n
        case .beforeSchool(let n, _): next = n
        case .afterSchool: break
        }
        if let eating { title = "\(lunch!) Lunch"; left = eating }
        else {
            switch cur {
            case .inClass(let p, let l, _): title = periodName(day, p); left = l
            case .passing(_, let u): title = "Passing period"; left = u; leftLabel = "until the bell"
            case .beforeSchool(_, let u): title = "Before school"; left = u; leftLabel = "until school starts"
            case .afterSchool: title = "School's out"
            }
        }
        var nextText: String? = nil, nextShort: String? = nil
        if let eating, let p = current, let cl = curLeft, eating < cl {
            nextText = "Then: back to \(periodName(day, p)) until \(fmtTime(p.end))"
            nextShort = "Then: \(shortName(day, p)) · \(fmtTime(p.end))"
        } else if let n = next {
            nextText = "Next: \(periodName(day, n)) at \(fmtTime(n.start))"
            nextShort = "Next: \(shortName(day, n)) · \(fmtTime(n.start))"
        } else if current != nil {
            nextText = "Last block of the day"; nextShort = "Last block of the day"
        }
        let block: String? = eating != nil ? nil : Bell.periodBlock(current, day.dayLetter)
        var short = "Out"
        if let eating { short = "\(lunch!) Lunch"; _ = eating }
        else if let p = current { short = shortName(day, p) }
        else if case .passing = cur { short = "Passing" }
        else if case .beforeSchool = cur { short = "School" }
        var className: String? = nil
        if eating == nil, let p = current, let c = Bell.classFor(classes, day.dayLetter, p), !Bell.outOfSchool(c), !(p.advisory && c.name == "Advisory") { className = c.name }
        return SimpleState(now: now, day: day, title: title, left: left, leftLabel: leftLabel, next: nextText, current: current,
                           block: block, schedule: schedule(day, now, current), scheduleName: bell.scheduleName(day.scheduleType),
                           short: short, nextShort: nextShort, className: className)
    }

    // On a day off the app says when school is back ("Back Monday · Day C").
    private func nextSchoolDayText(_ day: DayInfo) -> String? {
        guard let back = calendar.nextSchoolDay(day.date) else { return nil }
        let info = calendar.dayInfo(back)
        let name = back.weekdayName
        let whenText: String
        if back == day.date.plusDays(1) { whenText = "tomorrow" }
        else if back.epochDay - day.date.epochDay < 7 { whenText = name }
        else { whenText = "\(name), \(CalDate.monthShort[back.ymd.month - 1]) \(back.ymd.day)" }
        return "Back \(whenText)" + (info.dayLetter.map { " · Day \($0)" } ?? "")
    }

    /// Once today has no more school (after the last bell, weekends, days off): when school is back and your first
    /// class then, as the phone widgets show it: ("Back tomorrow · Day C", "First: Chemistry · 7:45 AM"). nil while
    /// there's still school today (a countdown is running).
    public func backLines(_ st: SimpleState) -> (back: String, first: String?)? {
        if st.left != nil { return nil }
        guard let up = upcoming(after: st.now.date) else { return nil }
        let back = "Back \(up.daysAway == 1 ? "tomorrow" : up.when)" + (up.day.dayLetter.map { " · Day \($0)" } ?? "")
        return (back, up.first.map { "First: \(SimpleMode.rowName($0)) · \(fmtTime($0.start))" })
    }

    /// "Hour 3 – Chemistry" -> "Chemistry"; "Hour 3" stays; "B Lunch · if it's yours" -> "B Lunch".
    public static func rowName(_ r: ScheduleRow) -> String {
        if let cut = r.name.range(of: " – ") {
            let tail = String(r.name[cut.upperBound...])
            return tail == "out of school" ? r.name : tail
        }
        return r.name.replacingOccurrences(of: " · if it's yours", with: "")
    }

    /// The school day after `date` with its blocks (none marked now or done), nil when the calendar has none.
    public func upcoming(after date: CalDate) -> Upcoming? {
        guard let back = calendar.nextSchoolDay(date) else { return nil }
        let info = calendar.dayInfo(back)
        let away = back.epochDay - date.epochDay
        let when: String
        if away == 1 { when = "Tomorrow" }
        else if away < 7 { when = back.weekdayName }
        else { when = "\(back.weekdayName), \(CalDate.monthShort[back.ymd.month - 1]) \(back.ymd.day)" }
        return Upcoming(day: info, rows: schedule(info, SchoolNow(date: back, minutes: -1), nil),
                        scheduleName: bell.scheduleName(info.scheduleType), when: when, daysAway: away)
    }

    /// The next `count` weekdays from `date` on (today included), school or not: the week-ahead widget's days.
    public func weekdays(from date: CalDate, count: Int = 5) -> [(day: DayInfo, scheduleName: String)] {
        var out: [(day: DayInfo, scheduleName: String)] = []
        var d = date
        while out.count < count {
            if !d.isWeekend { let i = calendar.dayInfo(d); out.append((i, i.schoolDay ? bell.scheduleName(i.scheduleType) : "")) }
            d = d.plusDays(1)
        }
        return out
    }

    /// The day's blocks with the current one marked; lunch gets its own row after the hour it's in.
    public func schedule(_ day: DayInfo, _ now: SchoolNow, _ current: Period?) -> [ScheduleRow] {
        guard day.schoolDay else { return [] }
        let mine = Bell.lunchFor(classes, day.dayLetter)
        let mins = now.minutes.rounded(.down)
        let eating = mine != nil && bell.atLunch(day.scheduleType, mine, minutes: now.minutes) != nil
        var rows: [ScheduleRow] = []
        for p in bell.periods(day.scheduleType) {
            let start = Double(Bell.toMinutes(p.start)), end = Double(Bell.toMinutes(p.end))
            rows.append(ScheduleRow(start: p.start, end: p.end, name: periodName(day, p),
                                    note: p.note.map { "\($0.text) until \(fmtTime($0.end))" }, lunch: nil,
                                    block: Bell.periodBlock(p, day.dayLetter),
                                    now: !eating && current != nil && p.start == current!.start, done: mins >= end && start < end))
            if bell.isLunchPeriod(day.scheduleType, p) {
                for l in (mine.map { [$0] } ?? Bell.lunchNames) {
                    guard let t = bell.lunchTimes(day.scheduleType, l) else { continue }
                    rows.append(ScheduleRow(start: t.start, end: t.end, name: mine != nil ? "\(l) Lunch" : "\(l) Lunch · if it's yours",
                                            note: nil, lunch: l, block: nil, now: eating && l == mine,
                                            done: mins >= Double(Bell.toMinutes(t.end))))
                }
            }
        }
        return rows
    }

    /// The school's clock: the time zone from /api/calendar, corrected by the server's clock.
    public static func schoolNow(tz: String, offsetMs: Int64 = 0, now: Date = Date()) -> SchoolNow {
        let zone = TimeZone(identifier: tz) ?? TimeZone(identifier: "America/Chicago")!
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = zone
        let t = now.addingTimeInterval(Double(offsetMs) / 1000)
        let c = cal.dateComponents([.year, .month, .day, .hour, .minute, .second], from: t)
        return SchoolNow(date: CalDate(year: c.year!, month: c.month!, day: c.day!),
                         minutes: Double(c.hour! * 60 + c.minute!) + Double(c.second!) / 60.0) // whole seconds, as on the site
    }

    /// 50:27, or 1:05:09
    public static func countdown(_ mins: Double) -> String {
        let s = max(0, Int((mins * 60).rounded(.toNearestOrAwayFromZero)))
        let hh = s / 3600, mm = (s % 3600) / 60, ss = String(format: "%02d", s % 60)
        return hh > 0 ? "\(hh):\(String(format: "%02d", mm)):\(ss)" : "\(mm):\(ss)"
    }

    /// "51 min", "1 h 5 min": never "0 min" before the bell.
    public static func minutesText(_ mins: Double) -> String {
        let n = max(1, Int((mins - 1e-6).rounded(.up)))
        return n >= 60 ? "\(n / 60) h \(n % 60) min" : "\(n) min"
    }
}
