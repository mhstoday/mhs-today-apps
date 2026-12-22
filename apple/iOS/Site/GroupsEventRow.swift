import SwiftUI
import MhsCore

// An event on a group's page, as the Android app's EventRow (EventsScreen.kt): when and where, sign-ups,
// Report, and Edit / Delete for your own (the edit form as a sheet). Kept here, private to the Groups page.

private let categories: [(key: String, label: String)] = [
    ("school", "School"), ("sports", "Sports"), ("clubs", "Clubs"), ("community", "Community"), ("holidays", "Holidays"),
]

/// The site's ways of writing an event's day and time (Fmt.kt).
private enum When {
    static func shortDay(_ d: String) -> String {
        guard let c = CalDate(d) else { return d }
        return "\(c.weekdayName.prefix(3)), \(CalDate.monthShort[c.ymd.month - 1]) \(c.ymd.day)"
    }
    static func relativeDay(_ d: String, _ today: String) -> String {
        guard let t = CalDate(today) else { return shortDay(d) }
        if d == today { return "Today" }
        if d == t.plusDays(1).description { return "Tomorrow" }
        if d == t.plusDays(-1).description { return "Yesterday" }
        return shortDay(d)
    }
    static func lower(_ s: String) -> String { s == "Today" || s == "Tomorrow" ? s.lowercased() : s }
    static func time(_ hhmm: String?) -> String {
        guard let hhmm, !hhmm.isEmpty, hhmm.contains(":") else { return hhmm ?? "" }
        return Bell.formatTime(hhmm)
    }
    static let weekdays = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"]

    /// "Today · 3:00 – 5:00 PM", "Fri, Oct 23 – Sun, Oct 25", "Every Tue & Thu · 3:00 – 4:30 PM · next Thu, Oct 22"
    static func event(_ e: GroupsEvent, _ today: String) -> String {
        let at = e.time.map { " · \(time($0))\(e.endTime.map { " – \(time($0))" } ?? "")" } ?? ""
        if let r = e.repeatInfo {
            let days = r.days.compactMap { $0 >= 0 && $0 < 7 ? weekdays[$0] : nil }
            let list = days.count > 1 ? days.dropLast().joined(separator: ", ") + " & " + days.last! : days.first ?? ""
            return "Every \(list)\(at)" + (e.next.map { " · next \(lower(relativeDay($0, today)))" } ?? " · no more meetings")
        }
        guard let end = e.endDate else { return relativeDay(e.date, today) + at }
        guard let t = e.time else { return "\(relativeDay(e.date, today)) – \(relativeDay(end, today))" }
        return "\(relativeDay(e.date, today)), \(time(t)) – \(relativeDay(end, today))" + (e.endTime.map { ", \(time($0))" } ?? "")
    }
}

/// The badge colors of style.css for kinds of events.
private struct KindBadge: View {
    @Environment(\.site) private var c
    let kind: String, text: String
    var body: some View {
        let d = c.dark
        let (bg, fg): (Color, Color) = switch kind {
        case "holidays": d ? (Color(hex: 0x4D1D1A), Color(hex: 0xFFC1BB)) : (Color(hex: 0xFDE2E1), Color(hex: 0x8A1C14))
        case "clubs": d ? (Color(hex: 0x4A3F0E), Color(hex: 0xFDE58A)) : (Color(hex: 0xFDF3C4), Color(hex: 0x5C4A00))
        case "sports": d ? (Color(hex: 0x22345F), Color(hex: 0xC9D6FF)) : (Color(hex: 0xDBE4FF), Color(hex: 0x183890))
        case "community": d ? (Color(hex: 0x173D27), Color(hex: 0xA6E7BF)) : (Color(hex: 0xDCF3E4), Color(hex: 0x13562F))
        default: (c.border, c.text)
        }
        Badge(text: text, bg: bg, fg: fg)
    }
}

struct GroupsEventRow: View {
    @Environment(\.site) private var c
    let e: GroupsEvent
    let today: String
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    let go: (RootView.Screen) -> Void
    @State private var edit = false

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            FlowRow(spacing: 6, lineSpacing: 3) {
                Strong(e.title, size: 16)
                if let k = e.category, let label = categories.first(where: { $0.key == k })?.label { KindBadge(kind: k, text: label) }
                if e.hidden { Badge(text: "Hidden (reported)", bg: c.danger, fg: c.card) }
                if e.visibility == "group" { Badge(text: "Group members", bg: c.border, fg: c.text) }
                if e.visibility == "private" { Badge(text: "Private", bg: c.border, fg: c.text) }
            }
            Muted([When.event(e, today), e.location, e.groupName, e.by.map { "added by \($0)" }].compactMap { $0 }.joined(separator: " · "), size: 13)
            if let d = e.description { Text(d).font(.system(size: 14)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true) }
            if !e.invitees.isEmpty { Muted("Invited: \(e.invitees.joined(separator: ", "))", size: 13) }
            if let s = e.signup {
                HStack(spacing: 8) {
                    Muted(s.limit > 0 ? "\(s.count) of \(s.limit) signed up" : "\(s.count) signed up", size: 13)
                    if !e.signedIn {
                        LinkButton("Sign in to sign up") { go(.account) }
                    } else if s.me {
                        SecondaryButton("Cancel my spot", enabled: !actions.busy) {
                            actions.run("Taken off the list", then: reload) { try await Site.send("POST", "/api/events/\(e.id)/signup", ["on": false]) }
                        }
                    } else {
                        let full = s.limit > 0 && s.count >= s.limit
                        SmallButton(full ? "Full" : "Sign up", enabled: !full && !actions.busy) {
                            actions.run("You're signed up", then: reload) { try await Site.send("POST", "/api/events/\(e.id)/signup", ["on": true]) }
                        }
                    }
                }
                if !s.people.isEmpty { Muted(s.people.joined(separator: ", "), size: 13) }
            }
            if e.mine || (e.signedIn && !e.own) {
                FlowRow(spacing: 0) {
                    if e.signedIn && !e.own { ReportLink(kind: "event", id: e.id, what: "\"\(e.title)\"", actions: actions) }
                    if e.mine { LinkButton("Edit") { edit = true } }
                    if e.mine { DeleteLink(question: "Delete \"\(e.title)\"?", actions: actions, reload: reload) { try await Site.send("DELETE", "/api/events/\(e.id)") } }
                }
            }
        }
        .padding(.vertical, 6)
        .sheet(isPresented: $edit) {
            EditEventSheet(e: e, actions: actions, done: { edit = false; await reload() }).environment(\.site, c)
        }
    }
}

/// A time ("hh:mm", or "" for none) in the site's style, with a way to leave it empty.
private struct OptionalTime: View {
    @Environment(\.site) private var c
    let label: String
    @Binding var hhmm: String
    var body: some View {
        HStack {
            Text(label).font(.system(size: 13, weight: .semibold)).foregroundStyle(c.muted)
            Spacer(minLength: 4)
            if hhmm.isEmpty {
                LinkButton("Add a time") { hhmm = "15:00" }
            } else {
                DatePicker("", selection: Binding(get: { OptionalTime.f.date(from: hhmm) ?? Date() }, set: { hhmm = OptionalTime.f.string(from: $0) }),
                           displayedComponents: .hourAndMinute).labelsHidden()
                LinkButton("Clear") { hhmm = "" }
            }
        }
    }
    static let f: DateFormatter = { let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "HH:mm"; return f }()
}

/// A date ("yyyy-MM-dd", or "" for none) that can be left empty.
private struct OptionalDate: View {
    @Environment(\.site) private var c
    let label: String
    @Binding var ymd: String
    let start: String
    var body: some View {
        if ymd.isEmpty {
            HStack {
                Text(label).font(.system(size: 13, weight: .semibold)).foregroundStyle(c.muted)
                Spacer(minLength: 4)
                LinkButton("Add a date") { ymd = start }
            }
        } else {
            HStack(spacing: 4) { DateField(label: label, ymd: $ymd); LinkButton("Clear") { ymd = "" } }
        }
    }
}

private struct EditEventSheet: View {
    @Environment(\.site) private var c
    @Environment(\.dismiss) private var dismiss
    let e: GroupsEvent
    @ObservedObject var actions: Actions
    let done: () async -> Void
    @State private var title: String
    @State private var date: String
    @State private var time: String
    @State private var until: String
    @State private var endDate: String
    @State private var endTime: String
    @State private var location: String
    @State private var category: String
    @State private var limit: String
    @State private var description: String

    init(e: GroupsEvent, actions: Actions, done: @escaping () async -> Void) {
        self.e = e; self.actions = actions; self.done = done
        _title = State(initialValue: e.title); _date = State(initialValue: e.date); _time = State(initialValue: e.time ?? "")
        _until = State(initialValue: e.repeatInfo?.until ?? ""); _endDate = State(initialValue: e.endDate ?? "")
        _endTime = State(initialValue: e.endTime ?? ""); _location = State(initialValue: e.location ?? "")
        _category = State(initialValue: e.category ?? "school")
        _limit = State(initialValue: e.signup.flatMap { $0.limit > 0 ? String($0.limit) : nil } ?? "")
        _description = State(initialValue: e.description ?? "")
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                Text("Edit \"\(e.title)\"").font(.system(size: 20, weight: .bold)).foregroundStyle(c.text)
                Field(label: "Title", text: $title)
                DateField(label: e.repeatInfo != nil ? "First day" : "Date", ymd: $date)
                OptionalTime(label: "Starts (optional)", hhmm: $time)
                if e.repeatInfo != nil { DateField(label: "Repeats until", ymd: $until) }
                else { OptionalDate(label: "Ends on (optional, for several days)", ymd: $endDate, start: date) }
                OptionalTime(label: "Ends (optional)", hhmm: $endTime)
                Field(label: "Where (optional)", text: $location)
                Choice(label: "Kind", options: categories, value: $category)
                if e.signup != nil {
                    Field(label: "Sign-up limit (empty = no limit)",
                          text: Binding(get: { limit }, set: { limit = String($0.filter(\.isNumber).prefix(3)) }), keyboard: .numberPad)
                }
                Field(label: "Details (optional)", text: friendsLimited($description, 500), lines: 3)
                HStack {
                    Spacer()
                    LinkButton("Cancel") { dismiss() }
                    SmallButton("Save", enabled: !actions.busy) { save() }
                }.padding(.top, 6)
            }.padding(20)
        }
        .background(c.card.ignoresSafeArea())
    }

    private func save() {
        var body: JSON = ["title": title, "date": date, "time": time, "endTime": endTime, "location": location,
                          "category": category, "description": description]
        body["endDate"] = e.repeatInfo != nil || endDate.isEmpty ? NSNull() as Any : endDate as Any
        body["repeat"] = e.repeatInfo.map { r in ["days": r.days, "until": until, "skipNoSchool": r.skipNoSchool] as JSON as Any } ?? NSNull()
        if e.signup != nil { body["signup"] = ["limit": Int(limit) ?? 0] as JSON }
        let id = e.id
        let body2 = body
        actions.run("Event updated", then: done) { try await Site.send("PUT", "/api/events/\(id)", body2) }
    }
}
