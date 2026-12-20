import Foundation

/// A calendar date with no time or time zone (2026-12-17), counted in days since 1970-01-01, so day arithmetic
/// never depends on the device's time zone or daylight saving.
public struct CalDate: Hashable, Comparable, Sendable, CustomStringConvertible {
    public let epochDay: Int
    public init(epochDay: Int) { self.epochDay = epochDay }

    public init(year: Int, month: Int, day: Int) {
        // days from civil (Howard Hinnant's algorithm)
        let y = month <= 2 ? year - 1 : year
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let mp = (month + 9) % 12
        let doy = (153 * mp + 2) / 5 + day - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        self.epochDay = era * 146097 + doe - 719468
    }

    /// "2026-12-17" -> the date; nil when it isn't one.
    public init?(_ s: String?) {
        guard let s, s.count == 10 else { return nil }
        let p = s.split(separator: "-", omittingEmptySubsequences: false)
        guard p.count == 3, p[0].count == 4, p[1].count == 2, p[2].count == 2,
              let y = Int(p[0]), let m = Int(p[1]), let d = Int(p[2]), (1...12).contains(m), (1...31).contains(d) else { return nil }
        self.init(year: y, month: m, day: d)
    }

    public var ymd: (year: Int, month: Int, day: Int) {
        let z = epochDay + 719468
        let era = (z >= 0 ? z : z - 146096) / 146097
        let doe = z - era * 146097
        let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let d = doy - (153 * mp + 2) / 5 + 1
        let m = mp < 10 ? mp + 3 : mp - 9
        return (yoe + era * 400 + (m <= 2 ? 1 : 0), m, d)
    }

    /// 1 = Monday ... 7 = Sunday
    public var weekday: Int { ((epochDay + 3) % 7 + 7) % 7 + 1 }
    public var isWeekend: Bool { weekday >= 6 }

    public func plusDays(_ n: Int) -> CalDate { CalDate(epochDay: epochDay + n) }
    public static func < (a: CalDate, b: CalDate) -> Bool { a.epochDay < b.epochDay }

    public var description: String {
        let v = ymd
        return String(format: "%04d-%02d-%02d", v.year, v.month, v.day)
    }

    public static let weekdayNames = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]
    public static let monthShort = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
    public static let monthLong = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]
    public var weekdayName: String { Self.weekdayNames[weekday - 1] }
    /// "Thursday, December 17"
    public var longText: String { "\(weekdayName), \(Self.monthLong[ymd.month - 1]) \(ymd.day)" }
}
