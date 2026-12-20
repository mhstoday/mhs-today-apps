import Foundation

// A port of MHS Today's public/js/bellSchedule.js (and shared/Bell.kt): the bell schedules, the color-block
// rotation and lunches. One Bell per school calendar, because the calendar's custom schedules (MukReady...)
// sit next to the built-in ones.

/// One of your classes, from /api/classes: { name, teacher?, room?, lunch? }.
public struct SchoolClass: Hashable, Codable, Sendable {
    public var name: String
    public var teacher: String
    public var room: String
    public var lunch: String?
    public init(name: String, teacher: String = "", room: String = "", lunch: String? = nil) {
        self.name = name; self.teacher = teacher; self.room = room; self.lunch = lunch
    }
}

public struct TimeRange: Hashable, Sendable {
    public var start: String, end: String
    public init(_ start: String, _ end: String) { self.start = start; self.end = end }
}

/// One period of a bell schedule. `hour` is 1-6; `advisory` marks an advisory period.
public struct Period: Hashable, Sendable {
    public struct Note: Hashable, Sendable { public var text: String, start: String, end: String }
    public var label: String, start: String, end: String
    public var hour: Int?
    public var advisory = false
    public var block: String?
    public var lunch = false
    public var info: String?
    public var note: Note?
    public init(_ label: String, _ start: String, _ end: String, hour: Int? = nil, advisory: Bool = false,
                block: String? = nil, lunch: Bool = false, info: String? = nil, note: Note? = nil) {
        self.label = label; self.start = start; self.end = end; self.hour = hour; self.advisory = advisory
        self.block = block; self.lunch = lunch; self.info = info; self.note = note
    }
}

public enum Current {
    case beforeSchool(next: Period, minutesUntil: Double)
    case inClass(period: Period, minutesLeft: Double, next: Period?)
    case passing(next: Period, minutesUntil: Double)
    case afterSchool
}

public struct Bell {
    public static let lunchHour = 4
    public static let advisoryKey = "advisory"
    public static let lunchNames = ["A", "B", "C"]
    public static let blockKeys = ["yellow", "red", "pink", "green", "orange", "purple", "silver", "blue"]

    /// The color of each block (0xRRGGBB), for a little dot next to a class.
    public static let blockColors: [String: UInt32] = [
        "yellow": 0xFFE14D, "red": 0xC62828, "pink": 0xC2189B, "green": 0x15803D,
        "orange": 0xC2410C, "purple": 0xC7A6FF, "silver": 0x6B7280, "blue": 0x2F6FBF,
    ]

    /// rotation[letter][hour - 1] = block
    public static let rotation: [Character: [String]] = [
        "A": ["yellow", "red", "pink", "green", "purple", "silver"],
        "B": ["blue", "red", "pink", "orange", "green", "silver"],
        "C": ["yellow", "blue", "pink", "orange", "purple", "green"],
        "D": ["yellow", "red", "blue", "orange", "purple", "silver"],
    ]

    static let builtIn: [String: [Period]] = [
        "daily": [
            Period("Hour 1", "07:30", "08:32", hour: 1),
            Period("Hour 2", "08:37", "09:39", hour: 2),
            Period("Hour 3", "09:44", "10:51", hour: 3, note: Period.Note(text: "MTV & Announcements", start: "09:44", end: "09:49")),
            Period("Hour 4 (+ Lunch)", "10:56", "12:31", hour: 4),
            Period("Hour 5", "12:36", "13:38", hour: 5),
            Period("Hour 6", "13:43", "14:45", hour: 6),
        ],
        "advisory": [
            Period("Hour 1", "07:30", "08:27", hour: 1),
            Period("Hour 2", "08:32", "09:29", hour: 2),
            Period("Hour 3", "09:34", "10:31", hour: 3),
            Period("Advisory", "10:36", "11:06", advisory: true),
            Period("Hour 4 (+ Lunch)", "11:11", "12:41", hour: 4),
            Period("Hour 5", "12:46", "13:43", hour: 5),
            Period("Hour 6", "13:48", "14:45", hour: 6),
        ],
        "early_release": [
            Period("Hour 1", "07:30", "08:13", hour: 1),
            Period("Hour 2", "08:18", "09:01", hour: 2),
            Period("Hour 3", "09:06", "09:49", hour: 3),
            Period("Hour 4 (+ Lunch)", "09:54", "11:09", hour: 4),
            Period("Hour 5", "11:14", "11:57", hour: 5),
            Period("Hour 6", "12:02", "12:45", hour: 6),
        ],
    ]
    static let builtInNames = ["daily": "Regular", "advisory": "Advisory", "early_release": "Early release"]
    static let builtInLunches: [String: [String: TimeRange]] = [
        "daily": ["A": TimeRange("10:56", "11:21"), "B": TimeRange("11:31", "11:56"), "C": TimeRange("12:06", "12:31")],
        "advisory": ["A": TimeRange("11:11", "11:36"), "B": TimeRange("11:41", "12:06"), "C": TimeRange("12:16", "12:41")],
        "early_release": ["A": TimeRange("09:54", "10:19"), "B": TimeRange("10:19", "10:44"), "C": TimeRange("10:44", "11:09")],
    ]

    public private(set) var schedules: [String: [Period]]
    public private(set) var lunches: [String: [String: TimeRange]]
    private var labels: [String: String]

    public init(calendar: SchoolCalendar?) {
        var s = Bell.builtIn, l = Bell.builtInLunches, names = Bell.builtInNames
        for (key, t) in (calendar?.customTypes ?? [:]) where Bell.builtIn[key] == nil && !t.periods.isEmpty {
            s[key] = t.periods
            names[key] = t.label
            let h4 = t.periods.first { $0.lunch } ?? t.periods.first { $0.hour == Bell.lunchHour }
            let shift = h4.map { Bell.toMinutes($0.start) - Bell.toMinutes(Bell.builtIn["daily"]![Bell.lunchHour - 1].start) } ?? 0
            let daily = Bell.builtInLunches["daily"]!
            var m: [String: TimeRange] = [:]
            for name in Bell.lunchNames {
                m[name] = t.lunches[name] ?? TimeRange(
                    Bell.fromMinutes(Double(Bell.toMinutes(daily[name]!.start) + shift)),
                    Bell.fromMinutes(Double(Bell.toMinutes(daily[name]!.end) + shift)))
            }
            l[key] = m
        }
        schedules = s; lunches = l; labels = names
    }

    public func periods(_ key: String) -> [Period] { schedules[key] ?? schedules["daily"]! }
    public func scheduleName(_ key: String) -> String { labels[key] ?? "Regular" }

    public func currentPeriod(_ key: String, minutes: Double) -> Current {
        let ps = periods(key)
        for (i, p) in ps.enumerated() {
            let start = Double(Bell.toMinutes(p.start)), end = Double(Bell.toMinutes(p.end))
            if minutes >= start && minutes < end { return .inClass(period: p, minutesLeft: end - minutes, next: i + 1 < ps.count ? ps[i + 1] : nil) }
        }
        let first = Double(Bell.toMinutes(ps[0].start))
        if minutes < first { return .beforeSchool(next: ps[0], minutesUntil: first - minutes) }
        if let n = ps.first(where: { Double(Bell.toMinutes($0.start)) > minutes }) {
            return .passing(next: n, minutesUntil: Double(Bell.toMinutes(n.start)) - minutes)
        }
        return .afterSchool
    }

    public func lunchTimes(_ key: String, _ lunch: String?) -> TimeRange? {
        guard let lunch, Bell.lunchNames.contains(lunch) else { return nil }
        return (lunches[key] ?? lunches["daily"]!)[lunch]
    }

    /// Minutes left of that lunch when `minutes` is inside it, else nil.
    public func atLunch(_ key: String, _ lunch: String?, minutes: Double) -> Double? {
        guard let t = lunchTimes(key, lunch) else { return nil }
        let start = Double(Bell.toMinutes(t.start)), end = Double(Bell.toMinutes(t.end))
        return minutes >= start && minutes < end ? end - minutes : nil
    }

    /// Lunch is in Hour 4 as a rule; a custom schedule can mark another period with `lunch: true`.
    public func isLunchPeriod(_ key: String, _ p: Period?) -> Bool {
        guard let p else { return false }
        if let marked = periods(key).first(where: { $0.lunch }) {
            return p == marked || (p.start == marked.start && p.end == marked.end)
        }
        return p.hour == Bell.lunchHour
    }

    public static func blockFor(_ letter: Character?, _ hour: Int?) -> String? {
        guard let letter, let hour, let row = rotation[letter], hour >= 1, hour <= row.count else { return nil }
        return row[hour - 1]
    }

    /// Which color block (or "advisory") a period is for on that day letter, or nil when it isn't a class.
    public static func periodBlock(_ p: Period?, _ letter: Character?) -> String? {
        guard let p else { return nil }
        if let b = p.block, blockKeys.contains(b) { return b }
        return p.advisory ? advisoryKey : blockFor(letter, p.hour)
    }

    public static func classFor(_ classes: [String: SchoolClass], _ letter: Character?, _ p: Period?) -> SchoolClass? {
        periodBlock(p, letter).flatMap { classes[$0] }
    }

    public static func lunchFor(_ classes: [String: SchoolClass], _ letter: Character?) -> String? {
        guard let c = blockFor(letter, lunchHour).flatMap({ classes[$0] }), let l = c.lunch, lunchNames.contains(l) else { return nil }
        return l
    }

    private static let outOfSchoolRegex = try! NSRegularExpression(
        pattern: #"\b(early\s*release|late\s*(arrival|start)|release\s*time|work\s*release)\b"#, options: [.caseInsensitive])

    /// A "class" that means you're not at school then: Early Release, Late Arrival (from Infinite Campus).
    public static func outOfSchool(_ c: SchoolClass?) -> Bool {
        guard let c else { return false }
        return outOfSchoolRegex.firstMatch(in: c.name, range: NSRange(c.name.startIndex..., in: c.name)) != nil
    }

    public static func toMinutes(_ hhmm: String) -> Int {
        let p = hhmm.split(separator: ":")
        return (Int(p[0]) ?? 0) * 60 + (Int(p[1]) ?? 0)
    }

    public static func fromMinutes(_ n: Double) -> String {
        let m = max(0, min(23 * 60 + 59, Int(n.rounded(.toNearestOrAwayFromZero))))
        return String(format: "%02d:%02d", m / 60, m % 60)
    }

    /// "13:43" -> "1:43 PM"
    public static func formatTime(_ hhmm: String) -> String {
        let p = hhmm.split(separator: ":")
        let h = Int(p[0]) ?? 0, m = Int(p[1]) ?? 0
        return "\(h % 12 == 0 ? 12 : h % 12):\(String(format: "%02d", m)) \(h < 12 ? "AM" : "PM")"
    }

    /// /api/classes: { block: { name, teacher, room, lunch } }
    public static func classes(from json: Any?) -> [String: SchoolClass] {
        guard let o = json as? [String: Any] else { return [:] }
        var out: [String: SchoolClass] = [:]
        for (k, v) in o {
            guard let c = v as? [String: Any], let name = c["name"] as? String, !name.isEmpty else { continue }
            let lunch = (c["lunch"] as? String).flatMap { lunchNames.contains($0) ? $0 : nil }
            out[k] = SchoolClass(name: name, teacher: c["teacher"] as? String ?? "", room: c["room"] as? String ?? "", lunch: lunch)
        }
        return out
    }
}
