import Foundation
import MhsCore

/// What the class timer shows at one moment, from a DayTimeline entry.
struct ClassMoment {
    let title: String, subtitle: String
    let next: String?
    let start: Date, end: Date
    let blockColor: UInt32?
    let hasProgress: Bool
}

extension DayTimeline.Entry {
    /// nil when there is nothing to count down to (no school, after school, or long before the first bell).
    func moment(now: Date, beforeSchoolLead: TimeInterval = 30 * 60) -> ClassMoment? {
        guard let until, let left = state.left else { return nil }
        let isClass = state.current != nil
        let passing = state.leftLabel == "until the bell"
        let before = state.leftLabel == "until school starts"
        guard isClass || passing || (before && left * 60 <= beforeSchoolLead) else { return nil }
        var start = max(self.start ?? now, now.addingTimeInterval(-6 * 3600))
        var progress = false
        if let p = state.current {
            let total = Double(Bell.toMinutes(p.end) - Bell.toMinutes(p.start)) * 60
            // the countdown is the block's own (not a lunch inside it)
            if abs((Double(Bell.toMinutes(p.end)) - state.now.minutes) - left) < 0.05 { start = until.addingTimeInterval(-total); progress = total > 0 }
        }
        if start >= until { start = until.addingTimeInterval(-60) }
        let letter = state.day.dayLetter.map { " · Day \($0)" } ?? ""
        let sub: String
        if let p = state.current { sub = (p.advisory ? "Advisory" : p.label.replacingOccurrences(of: " (+ Lunch)", with: "")) + letter }
        else { sub = (state.scheduleName.isEmpty ? "School" : state.scheduleName) + letter }
        let shownTitle: String = {
            if let p = state.current, state.title.hasPrefix(p.label + " – ") { return state.className ?? state.short }
            return state.title
        }()
        return ClassMoment(title: shownTitle, subtitle: sub, next: state.nextShort, start: start, end: until,
                           blockColor: state.block.flatMap { Bell.blockColors[$0] }, hasProgress: progress)
    }
}
