import Foundation

// A port of MHS Today's public/js/calendar.js (and shared/SchoolCalendar.kt): day letters, days off and which
// bell schedule a day uses, worked out from the school calendar that /api/calendar returns.

public struct LetterFix: Sendable { public let date: CalDate; public let letter: Character }
public struct CustomType: Sendable { public let label: String; public let periods: [Period]; public let lunches: [String: TimeRange] }

public struct DayInfo: Sendable {
    public let date: CalDate
    public let schoolDay: Bool
    public let reason: String? // "weekend" | "no-school" | nil
    public let label: String
    public let dayLetter: Character?
    public let scheduleType: String
}

public final class SchoolCalendar: @unchecked Sendable {
    public let tz: String
    public let letterFixes: [LetterFix]
    private let noSchool: [String: String]
    private let types: [String: String]
    private let weekdayTypes: [String: String]
    public let customTypes: [String: CustomType]
    private var letterCache: [Int: Character?] = [:]
    private let lock = NSLock()

    static let letters: [Character] = ["A", "B", "C", "D"]
    static let maxSpanDays = 1500

    init(tz: String, letterFixes: [LetterFix], noSchool: [String: String], types: [String: String],
         weekdayTypes: [String: String], customTypes: [String: CustomType]) {
        self.tz = tz; self.letterFixes = letterFixes; self.noSchool = noSchool; self.types = types
        self.weekdayTypes = weekdayTypes; self.customTypes = customTypes
    }

    private func isSchoolDay(_ d: CalDate) -> Bool { !d.isWeekend && noSchool[d.description] == nil }

    public func letter(for d: CalDate) -> Character? {
        lock.lock(); defer { lock.unlock() }
        if let c = letterCache[d.epochDay] { return c }
        let c = countLetter(d)
        letterCache[d.epochDay] = .some(c)
        return c
    }

    private func countLetter(_ d: CalDate) -> Character? {
        guard !letterFixes.isEmpty else { return nil }
        var fix = letterFixes[0]
        for f in letterFixes { if f.date <= d { fix = f } else { break } }
        guard let base = Self.letters.firstIndex(of: fix.letter) else { return nil }
        let target = d.epochDay, anchor = fix.date.epochDay
        if abs(target - anchor) > Self.maxSpanDays { return nil }
        var n = 0
        if target >= anchor {
            var t = anchor
            while t < target { if isSchoolDay(CalDate(epochDay: t)) { n += 1 }; t += 1 }
        } else {
            var t = target
            while t < anchor { if isSchoolDay(CalDate(epochDay: t)) { n -= 1 }; t += 1 }
        }
        return Self.letters[(((base + n) % 4) + 4) % 4]
    }

    public func dayInfo(_ d: CalDate) -> DayInfo {
        let key = d.description
        if d.isWeekend { return DayInfo(date: d, schoolDay: false, reason: "weekend", label: "", dayLetter: nil, scheduleType: "daily") }
        if let l = noSchool[key] { return DayInfo(date: d, schoolDay: false, reason: "no-school", label: l, dayLetter: nil, scheduleType: "daily") }
        let type = types[key] ?? weekdayTypes[String(d.weekday)] ?? "daily"
        return DayInfo(date: d, schoolDay: true, reason: nil, label: "", dayLetter: letter(for: d), scheduleType: type)
    }

    /// The nearest school day after (step 1) or before (step -1) `d`, within about a year.
    public func nextSchoolDay(_ d: CalDate, step: Int = 1) -> CalDate? {
        var t = d
        for _ in 0..<400 { t = t.plusDays(step); if isSchoolDay(t) { return t } }
        return nil
    }

    // MARK: reading /api/calendar

    /// Reads the `calendar` object of /api/calendar (plus its `tz`). Anything malformed is skipped.
    public static func from(tz: String, calendar cal: [String: Any]) -> SchoolCalendar {
        var fixes: [LetterFix] = []
        for f in (cal["letterFixes"] as? [[String: Any]]) ?? [] {
            guard let date = CalDate(f["date"] as? String), let l = (f["letter"] as? String), l.count == 1,
                  let ch = l.first, letters.contains(ch) else { continue }
            fixes.append(LetterFix(date: date, letter: ch))
        }
        if fixes.isEmpty, let date = CalDate(cal["anchorDate"] as? String) { // a calendar from before the list
            let l = (cal["anchorLetter"] as? String) ?? "A"
            if l.count == 1, let ch = l.first, letters.contains(ch) { fixes.append(LetterFix(date: date, letter: ch)) }
        }
        fixes.sort { $0.date < $1.date }
        var custom: [String: CustomType] = [:]
        for (k, v) in (cal["customTypes"] as? [String: Any]) ?? [:] {
            guard let t = v as? [String: Any] else { continue }
            let periods = parsePeriods(t["periods"] as? [Any])
            if periods.isEmpty { continue }
            custom[k] = CustomType(label: (t["label"] as? String) ?? k, periods: periods, lunches: parseLunches(t["lunches"] as? [String: Any]))
        }
        return SchoolCalendar(tz: tz, letterFixes: fixes, noSchool: stringMap(cal["noSchool"]), types: stringMap(cal["types"]),
                              weekdayTypes: stringMap(cal["weekdayTypes"]), customTypes: custom)
    }

    private static func stringMap(_ v: Any?) -> [String: String] {
        var out: [String: String] = [:]
        for (k, x) in (v as? [String: Any]) ?? [:] { out[k] = x as? String ?? "" }
        return out
    }

    private static func isTime(_ s: String) -> Bool {
        s.range(of: #"^([01]\d|2[0-3]):[0-5]\d$"#, options: .regularExpression) != nil
    }

    static func parsePeriods(_ arr: [Any]?) -> [Period] {
        var out: [Period] = []
        for item in arr ?? [] {
            guard let p = item as? [String: Any], let start = p["start"] as? String, let end = p["end"] as? String,
                  isTime(start), isTime(end) else { continue }
            let raw = p["hour"]
            var hour: Int? = nil
            if let n = raw as? NSNumber, (1...6).contains(n.intValue) { hour = n.intValue }
            let advisory = (raw as? String) == "advisory"
            let block = (p["block"] as? String).flatMap { Bell.blockKeys.contains($0) ? $0 : nil }
            let info = (p["info"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            out.append(Period((p["label"] as? String) ?? "", start, end, hour: hour, advisory: advisory, block: block,
                              lunch: (p["lunch"] as? Bool) ?? false, info: info))
        }
        return out
    }

    private static func parseLunches(_ o: [String: Any]?) -> [String: TimeRange] {
        var out: [String: TimeRange] = [:]
        for l in Bell.lunchNames {
            if let t = o?[l] as? [String: Any], let s = t["start"] as? String, let e = t["end"] as? String, isTime(s), isTime(e) {
                out[l] = TimeRange(s, e)
            }
        }
        return out
    }
}
