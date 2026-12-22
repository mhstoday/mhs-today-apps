import SwiftUI
import MhsCore

// Helpers for the Assignments and Events pages, as in the Android app's ui/site/Fmt.kt and Forms.kt:
// the site's ways of writing dates and times, the kind badges, and the date / time / text inputs and the
// form sheet (Android's FormDialog).

/// The site's ways of writing dates and times (public/js/app.js). Dates are "yyyy-mm-dd".
enum AssignmentsFmt {
    static let kinds: [(key: String, label: String)] = [("test", "Test"), ("quiz", "Quiz"), ("assignment", "Assignment"), ("project", "Project")]
    static let categories: [(key: String, label: String)] = [("school", "School"), ("sports", "Sports"), ("clubs", "Clubs"),
                                                              ("community", "Community"), ("holidays", "Holidays")]
    static func kindLabel(_ k: String?) -> String? { kinds.first { $0.key == k }?.label }
    static func categoryLabel(_ k: String?) -> String? { categories.first { $0.key == k }?.label }

    /// Sun = 0 ... Sat = 6, as the site counts weekdays.
    static let weekdayShort = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"]

    static func addDays(_ d: String, _ n: Int) -> String { CalDate(d)?.plusDays(n).description ?? d }

    /// 0 = Sunday ... 6 = Saturday
    static func weekday(_ d: String) -> Int? { CalDate(d).map { $0.weekday % 7 } }

    /// "Mon, Oct 5"
    static func shortDay(_ d: String) -> String {
        guard let c = CalDate(d) else { return d }
        return "\(weekdayShort[c.weekday % 7]), \(CalDate.monthShort[c.ymd.month - 1]) \(c.ymd.day)"
    }

    static func relativeDay(_ d: String, _ today: String) -> String {
        if d == today { return "Today" }
        if d == addDays(today, 1) { return "Tomorrow" }
        if d == addDays(today, -1) { return "Yesterday" }
        return shortDay(d)
    }

    private static func lowerToday(_ s: String) -> String { s == "Today" || s == "Tomorrow" ? s.lowercased() : s }

    /// "Due tomorrow", "Due Mon, Oct 5"
    static func due(_ d: String, _ today: String) -> String { "Due \(lowerToday(relativeDay(d, today)))" }

    static func time(_ hhmm: String?) -> String {
        guard let hhmm, !hhmm.isEmpty else { return "" }
        let p = hhmm.split(separator: ":")
        guard p.count >= 2, Int(p[0]) != nil, Int(p[1]) != nil else { return hhmm }
        return Bell.formatTime(hhmm)
    }

    /// "Today · 3:00 – 5:00 PM", "Fri, Oct 23 – Sun, Oct 25", "Every Tue & Thu · 3:00 – 4:30 PM · next Thu, Oct 22"
    static func eventWhen(_ e: EventsItem, _ today: String) -> String {
        let day = { (d: String) in relativeDay(d, today) }
        if let r = e.repeat {
            let days = r.days.compactMap { (0..<7).contains($0) ? weekdayShort[$0] : nil }
            let list = days.count > 1 ? days.dropLast().joined(separator: ", ") + " & " + days.last! : days.first ?? ""
            let at = e.time.map { " · \(time($0))" + (e.endTime.map { " – \(time($0))" } ?? "") } ?? ""
            return "Every \(list)\(at)" + (e.next.map { " · next \(lowerToday(day($0)))" } ?? " · no more meetings")
        }
        guard let endDate = e.endDate else {
            return day(e.date) + (e.time.map { " · \(time($0))" + (e.endTime.map { " – \(time($0))" } ?? "") } ?? "")
        }
        guard let t = e.time else { return "\(day(e.date)) – \(day(endDate))" }
        return "\(day(e.date)), \(time(t)) – \(day(endDate))" + (e.endTime.map { ", \(time($0))" } ?? "")
    }

    /// Today at school ("yyyy-mm-dd"), and the next school day (when things are due, by default).
    @MainActor
    static func today(_ snap: Snapshot) -> String {
        if let cal = snap.calendar { return SimpleMode.schoolNow(tz: cal.tz, offsetMs: snap.offsetMs).date.description }
        return DateField.format.string(from: Date())
    }
    @MainActor
    static func nextSchoolDay(_ snap: Snapshot, _ today: String) -> String {
        guard let cal = snap.calendar, let d = CalDate(today) else { return "" }
        return cal.nextSchoolDay(d)?.description ?? ""
    }
}

/// "Test", "Quiz", "Sports"...: a badge in the kind's color (KindBadge in SiteUi.kt).
struct AssignmentsKindBadge: View {
    @Environment(\.site) private var c
    let kind: String, text: String
    var body: some View { let (bg, fg) = colors(); Badge(text: text, bg: bg, fg: fg) }
    private func colors() -> (Color, Color) {
        let d = c.dark
        switch kind {
        case "test", "holidays": return d ? (Color(hex: 0x4D1D1A), Color(hex: 0xFFC1BB)) : (Color(hex: 0xFDE2E1), Color(hex: 0x8A1C14))
        case "quiz", "clubs": return d ? (Color(hex: 0x4A3F0E), Color(hex: 0xFDE58A)) : (Color(hex: 0xFDF3C4), Color(hex: 0x5C4A00))
        case "assignment", "sports": return d ? (Color(hex: 0x22345F), Color(hex: 0xC9D6FF)) : (Color(hex: 0xDBE4FF), Color(hex: 0x183890))
        case "project", "community": return d ? (Color(hex: 0x173D27), Color(hex: 0xA6E7BF)) : (Color(hex: 0xDCF3E4), Color(hex: 0x13562F))
        default: return (c.border, c.text)
        }
    }
}

/// A card header with something small on the right ("3 to do").
struct AssignmentsCardHead: View {
    @Environment(\.site) private var c
    let title: String; var aside: String?
    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(title).font(.system(size: 19, weight: .bold)).foregroundStyle(c.text)
            Spacer(minLength: 4)
            if let aside { Muted(aside, size: 13) }
        }
    }
}

/// A checkbox (Android's Checkbox).
struct AssignmentsCheckbox: View {
    @Environment(\.site) private var c
    let on: Bool; var enabled = true; let toggle: (Bool) -> Void
    var body: some View {
        Button { toggle(!on) } label: {
            Image(systemName: on ? "checkmark.square.fill" : "square").font(.system(size: 22))
                .foregroundStyle(on ? c.primary : c.muted).frame(width: 36, height: 36).contentShape(Rectangle())
        }.buttonStyle(.plain).disabled(!enabled).opacity(enabled ? 1 : 0.5)
    }
}

/// A text box that keeps to `max` characters (TextInput in Forms.kt).
struct AssignmentsText: View {
    let label: String
    @Binding var text: String
    var max = 120, lines = 1, number = false
    var body: some View {
        Field(label: label, text: Binding(get: { text }, set: { v in
            var s = number ? v.filter(\.isNumber) : v
            if s.count > max { s = String(s.prefix(max)) }
            text = s
        }), lines: lines, keyboard: number ? .numberPad : .default)
    }
}

/// The box a picker sits in: a label over it, the site's input look.
private struct PickerBox<Content: View>: View {
    @Environment(\.site) private var c
    let label: String
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(label).font(.system(size: 13, weight: .semibold)).foregroundStyle(c.muted).lineLimit(2)
            HStack(spacing: 4) { content; Spacer(minLength: 0) }
                .padding(.horizontal, 6).frame(minHeight: 38)
                .background(c.bg, in: RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(c.border, lineWidth: 1))
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct PickerEmpty: View {
    @Environment(\.site) private var c
    let text: String; let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(text).font(.system(size: 15)).foregroundStyle(c.muted).padding(.horizontal, 4)
                .frame(maxWidth: .infinity, minHeight: 36, alignment: .leading).contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}

private struct PickerClear: View {
    @Environment(\.site) private var c
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: "xmark.circle.fill").font(.system(size: 17)).foregroundStyle(c.muted).frame(width: 30, height: 34)
        }.buttonStyle(.plain).accessibilityLabel("Clear")
    }
}

/// A date ("yyyy-mm-dd", or "" for none when `optional`) — DateField in Forms.kt.
struct AssignmentsDateField: View {
    let label: String
    @Binding var ymd: String
    var optional = false
    var body: some View {
        let f = DateField.format
        PickerBox(label: label) {
            if ymd.isEmpty {
                PickerEmpty(text: optional ? "No date" : "Pick a date") { ymd = f.string(from: Date()) }
            } else {
                DatePicker("", selection: Binding(get: { f.date(from: ymd) ?? Date() }, set: { ymd = f.string(from: $0) }),
                           displayedComponents: .date).labelsHidden()
                if optional { PickerClear { ymd = "" } }
            }
        }
    }
}

/// A time ("HH:mm", or "" for none) — TimeField in Forms.kt.
struct AssignmentsTimeField: View {
    let label: String
    @Binding var hhmm: String
    var body: some View {
        PickerBox(label: label) {
            if hhmm.isEmpty {
                PickerEmpty(text: "No time") { hhmm = "15:00" }
            } else {
                DatePicker("", selection: Binding(get: { AssignmentsTimeField.date(hhmm) }, set: { hhmm = AssignmentsTimeField.text($0) }),
                           displayedComponents: .hourAndMinute).labelsHidden()
                PickerClear { hhmm = "" }
            }
        }
    }
    private static func date(_ s: String) -> Date {
        let p = s.split(separator: ":").compactMap { Int($0) }
        var dc = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        dc.hour = p.first ?? 15; dc.minute = p.count > 1 ? p[1] : 0
        return Calendar.current.date(from: dc) ?? Date()
    }
    private static func text(_ d: Date) -> String {
        let c = Calendar.current.dateComponents([.hour, .minute], from: d)
        return String(format: "%02d:%02d", c.hour ?? 0, c.minute ?? 0)
    }
}

/// A form in a sheet (FormDialog in Forms.kt): Cancel, and Save, which runs `onSave`.
struct AssignmentsFormSheet<Content: View>: View {
    @Environment(\.site) private var c
    let title: String
    var saveText = "Save changes"
    let busy: Bool
    let onCancel: () -> Void
    let onSave: () -> Void
    @ViewBuilder var content: Content

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) { content }.padding(16).frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(c.card)
            .navigationTitle(title).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel", action: onCancel) }
                ToolbarItem(placement: .confirmationAction) { Button(saveText, action: onSave).disabled(busy) }
            }
        }
        .presentationDetents([.large])
    }
}

/// "Are you sure?" before something that isn't deleting (Disconnect Google Tasks).
struct AssignmentsConfirmLink: View {
    let label: String, question: String, yes: String
    var danger = true
    let action: () -> Void
    @State private var asking = false
    var body: some View {
        LinkButton(label, danger: danger) { asking = true }
            .confirmationDialog(question, isPresented: $asking, titleVisibility: .visible) {
                Button(yes, role: .destructive, action: action)
            }
    }
}
