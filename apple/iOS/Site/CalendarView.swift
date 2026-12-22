import SwiftUI
import MhsCore

// Calendar (calendar.js), as in the Android app's CalendarScreen.kt: a month of everything: events, groups,
// tests, to-dos, plans, study, days off, and the school calendars you turned on.

private struct CalItem {
    let kind: String, cal: String?, calendar: String?, title: String, date: String, endDate: String?
    let time: String?, endTime: String?, group: String?, location: String?, details: String?

    init(_ o: JSON) {
        kind = o.str("kind") ?? "cal"; cal = o.str("cal"); calendar = o.str("calendar"); title = o.string("title")
        date = o.string("date"); endDate = o.str("endDate"); time = o.str("time"); endTime = o.str("endTime")
        group = o.str("group"); location = o.str("location"); details = o.has("details") ? o.str("details") : o.str("description")
    }
    /// The filter it belongs to: its kind, or "cal:<id>" for a school calendar's.
    var filterKey: String { kind == "cal" ? "cal:\(cal ?? "")" : kind }
}

private struct CalKind { let key: String, label: String }
private struct CalData { let teacher: Bool; let items: [CalItem]; let kinds: [CalKind] }

/// The colors of each kind (style.css: .kind-event { --k: … }).
private let calKindColors: [String: UInt32] = [
    "event": 0x2F6FBF, "group": 0x16A34A, "classwork": 0xE0731D, "study": 0x9B5DE5,
    "plan": 0x0E9AA7, "todo": 0xD6336C, "off": 0x8A8F98, "cal": 0xB45309,
]
private func calKindColor(_ kind: String) -> Color {
    Color(hex: calKindColors[String(kind.split(separator: ":", maxSplits: 1).first ?? "")] ?? 0x888888)
}

/// A month as a number (year * 12 + month - 1), so months count and compare.
private func calMonth(_ d: CalDate) -> Int { let v = d.ymd; return v.year * 12 + v.month - 1 }
private func calFirst(_ m: Int) -> CalDate { CalDate(year: m / 12, month: m % 12 + 1, day: 1) }
private func calTime(_ hhmm: String) -> String { hhmm.contains(":") ? Bell.formatTime(hhmm) : hhmm }

struct CalendarView: View {
    @Environment(\.site) private var c
    @EnvironmentObject var model: AppModel
    let go: (RootView.Screen) -> Void

    @StateObject private var loader = Loader<CalData> { f in
        // signed out: the sign-in card (the site answers 401 for your calendar)
        guard Demo.on || MhsEnv.repo.token != nil else { throw SiteError.notSignedIn }
        let user = try await f.obj("/api/me").obj("user")
        let items = try await f.obj("/api/me/calendar/items").objs("items").map(CalItem.init)
        let schoolCals = try await f.maybe { () async throws -> [CalKind] in
            let sc = try await f.obj("/api/me/school-calendars")
            if !sc.bool("enabled") { return [] }
            return sc.objs("calendars").filter { $0.bool("on") }.map { CalKind(key: "cal:\($0.string("id"))", label: $0.string("label")) }
        } ?? []
        let teacher = user?.string("role") == "teacher"
        let kinds: [CalKind] = teacher
            ? (user?.bool("teacherPending") == true ? [] : [CalKind(key: "plan", label: "My lesson plans")])
                + [CalKind(key: "group", label: "My groups"), CalKind(key: "off", label: "Days off")]
            : [CalKind(key: "event", label: "Events"), CalKind(key: "group", label: "My groups"), CalKind(key: "classwork", label: "Tests & assignments"),
               CalKind(key: "todo", label: "My to-dos"), CalKind(key: "plan", label: "Lesson plans"), CalKind(key: "study", label: "Study"),
               CalKind(key: "off", label: "Days off")]
        return CalData(teacher: teacher, items: items, kinds: kinds + schoolCals)
    }
    @StateObject private var actions = Actions()
    @State private var month: Int?          // nil: this month
    @State private var picked: CalDate?
    @State private var earlier = false
    @State private var hidden: Set<String> = []

    var body: some View {
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
            if let cal = model.snap.calendar { page(d, cal) }
            else { Muted("Connect to the internet once to get the school calendar.").padding(32) }
        }
        .onChange(of: model.snap.signedIn) { Task { await loader.reload() } }
    }

    private var today: CalDate {
        if let cal = model.snap.calendar { return SimpleMode.schoolNow(tz: cal.tz, offsetMs: model.snap.offsetMs).date }
        let v = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        return CalDate(year: v.year!, month: v.month!, day: v.day!)
    }

    @ViewBuilder
    private func page(_ d: CalData, _ cal: SchoolCalendar) -> some View {
        let today = self.today
        let ym = month ?? calMonth(today)
        let first = calMonth(today.plusDays(-365)), last = calMonth(today.plusDays(365))
        let lettersFrom = cal.letterFixes.map(\.date).min()
        let shown = Set(d.kinds.map(\.key)).subtracting(hidden)
        let bell = Bell(calendar: cal)
        let on: (CalDate) -> [CalItem] = { day in
            let s = day.description
            return d.items.filter { shown.contains($0.filterKey) && $0.date <= s && ($0.endDate ?? $0.date) >= s }
                .sorted { ($0.time ?? "") < ($1.time ?? "") }
        }
        let offDay: (DayInfo) -> Bool = { di in shown.contains("off") && !di.schoolDay && di.reason != "weekend" }
        let note: (DayInfo) -> String = { di in
            if !di.schoolDay { return di.reason == "weekend" ? "" : (di.label.isEmpty ? "No school" : di.label) }
            var parts: [String] = []
            if let l = di.dayLetter, let from = lettersFrom, di.date >= from { parts.append("Day \(l)") }
            if di.scheduleType != "daily" { parts.append(bell.scheduleName(di.scheduleType)) }
            return parts.joined(separator: " · ")
        }

        PageTitle(text: "Calendar", sub: d.teacher ? "Your lesson plans, the events of the groups you advise, and days off."
                  : "Events, your clubs, tests and assignments, lesson plans, study sessions and days off, all in one place.")
        SiteCard {
            HStack(spacing: 4) {
                let f = calFirst(ym)
                Text("\(CalDate.monthLong[f.ymd.month - 1]) \(String(f.ymd.year))").font(.system(size: 20, weight: .bold)).foregroundStyle(c.text)
                Spacer(minLength: 4)
                SecondaryButton("←", enabled: ym > first) { set(ym - 1) }
                SecondaryButton("Today") { set(nil) }
                SecondaryButton("→", enabled: ym < last) { set(ym + 1) }
            }
            FlowRow(spacing: 6) {
                ForEach(d.kinds, id: \.key) { k in chip(k) }
            }.padding(.vertical, 4)
            monthGrid(cal, ym, today, on, offDay)
        }
        if let p = picked {
            SiteCard { dayList(cal, p, today, on(p), offDay(cal.dayInfo(p)), note(cal.dayInfo(p))) }
        }
        // every day of the month with something on it, from today (the earlier ones a tap away)
        let start = calFirst(ym), end = calFirst(ym + 1)
        let days = (0..<(end.epochDay - start.epochDay)).map { start.plusDays($0) }
            .filter { !on($0).isEmpty || offDay(cal.dayInfo($0)) }
        let from = calMonth(today) == ym && !earlier ? today : start
        let before = days.filter { $0 < from }.count
        let agenda = days.filter { $0 >= from }
        if before > 0 {
            SecondaryButton("Show \(before) earlier day\(before == 1 ? "" : "s") this month") { earlier = true }
                .frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity, alignment: .leading)
        }
        if agenda.isEmpty {
            Muted(shown.isEmpty ? "Every filter above is off." : before > 0 ? "Nothing else this month." : "Nothing this month.")
                .frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity, alignment: .leading)
        }
        ForEach(agenda, id: \.epochDay) { day in
            SiteCard { dayList(cal, day, today, on(day), offDay(cal.dayInfo(day)), note(cal.dayInfo(day))) }
        }
    }

    private func set(_ m: Int?) { month = m; picked = nil; earlier = false }

    private func chip(_ k: CalKind) -> some View {
        let sel = !hidden.contains(k.key)
        return Button {
            if sel { hidden.insert(k.key) } else { hidden.remove(k.key) }
        } label: {
            HStack(spacing: 6) {
                if sel { Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)).foregroundStyle(c.text) }
                Circle().fill(calKindColor(k.key)).frame(width: 8, height: 8)
                Text(k.label).font(.system(size: 13)).foregroundStyle(sel ? c.text : c.muted)
            }
            .padding(.horizontal, 10).frame(height: 32)
            .background(sel ? c.primary.opacity(0.16) : Color.clear, in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(sel ? Color.clear : c.border, lineWidth: 1))
            .contentShape(Rectangle())
        }.buttonStyle(.plain)
    }

    // MARK: the month: Monday to Sunday, each day's letter and a dot for each thing on it

    @ViewBuilder
    private func monthGrid(_ cal: SchoolCalendar, _ ym: Int, _ today: CalDate, _ on: @escaping (CalDate) -> [CalItem], _ offDay: @escaping (DayInfo) -> Bool) -> some View {
        let first = calFirst(ym), end = calFirst(ym + 1).plusDays(-1)
        let start = first.plusDays(-(first.weekday - 1))
        let weeks = (end.epochDay - start.epochDay) / 7 + 1
        VStack(spacing: 2) {
            HStack(spacing: 2) {
                ForEach(["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"], id: \.self) { w in
                    Text(w).font(.system(size: 11)).foregroundStyle(c.muted).frame(maxWidth: .infinity)
                }
            }
            ForEach(0..<weeks, id: \.self) { w in
                HStack(spacing: 2) {
                    ForEach(0..<7, id: \.self) { i in
                        let day = start.plusDays(w * 7 + i)
                        cell(cal.dayInfo(day), day, inMonth: calMonth(day) == ym, today: today, list: on(day), off: offDay(cal.dayInfo(day)))
                    }
                }
            }
        }
    }

    private func cell(_ di: DayInfo, _ day: CalDate, inMonth: Bool, today: CalDate, list: [CalItem], off: Bool) -> some View {
        let isPicked = day == picked, isToday = day == today
        let bg: Color = isPicked ? c.primary : isToday ? c.current : off ? c.border : .clear
        let fg = isPicked ? c.onPrimary : c.text
        return Button { picked = isPicked ? nil : day } label: {
            Color.clear.aspectRatio(0.85, contentMode: .fit)
                .overlay(alignment: .top) {
                    VStack(spacing: 1) {
                        Text("\(day.ymd.day)").font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(fg.opacity(inMonth ? (di.reason == "weekend" ? 0.55 : 1) : 0.3))
                        if di.schoolDay, let l = di.dayLetter {
                            Text(String(l)).font(.system(size: 10)).foregroundStyle(fg.opacity(inMonth ? 0.7 : 0.3))
                        }
                        HStack(spacing: 2) {
                            ForEach(Array(list.prefix(4).enumerated()), id: \.offset) { _, it in
                                Circle().fill(calKindColor(it.kind).opacity(inMonth ? 1 : 0.3)).frame(width: 5, height: 5)
                            }
                        }
                    }.padding(2)
                }
                .background(bg, in: RoundedRectangle(cornerRadius: 6))
                .overlay(RoundedRectangle(cornerRadius: 6).stroke(isToday ? c.gold : .clear, lineWidth: 1))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain).frame(maxWidth: .infinity)
    }

    // MARK: one day's list: its letter, a day off, and each thing on it

    @ViewBuilder
    private func dayList(_ cal: SchoolCalendar, _ d: CalDate, _ today: CalDate, _ list: [CalItem], _ off: Bool, _ note: String) -> some View {
        let di = cal.dayInfo(d)
        let s = d.description
        HStack(spacing: 8) {
            Text(d.longText).font(.system(size: 16, weight: .bold)).foregroundStyle(d == today ? c.primary : c.text)
            if !off && !note.isEmpty { Muted(note, size: 13) }
        }
        if off {
            kindLine("off") { Strong(di.label.isEmpty ? "No school" : di.label, size: 15) }
        }
        ForEach(Array(list.enumerated()), id: \.offset) { _, i in
            kindLine(i.kind) {
                let single = i.endDate == nil || i.endDate == i.date
                let whenText: String = {
                    if single { return i.time.map { calTime($0) + (i.endTime.map { " – \(calTime($0))" } ?? "") } ?? "All day" }
                    if s == i.date { return i.time.map { "Starts \(calTime($0))" } ?? "All day" }
                    if s == i.endDate, i.time != nil, let e = i.endTime { return "Ends \(calTime(e))" }
                    return "All day"
                }()
                Muted([whenText, i.group, i.location].compactMap { $0 }.joined(separator: " · "), size: 12)
                HStack(spacing: 6) {
                    if let k = i.calendar { Badge(text: k, bg: c.border, fg: c.text) }
                    Strong(i.title, size: 15)
                }
                if let det = i.details, !det.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Text(CalendarView.details(det)).font(.system(size: 14)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        if list.isEmpty && !off { Muted("Nothing on this day.", size: 13) }
    }

    /// A lesson plan's details without the "Lesson plan from <class>:" line the site puts first.
    private static func details(_ t: String) -> String {
        let prefix = "Lesson plan from "
        guard t.hasPrefix(prefix) else { return t }
        let rest = String(t.dropFirst(prefix.count))
        if let r = rest.range(of: ":\n") { return String(rest[r.upperBound...]) }
        return rest
    }

    private func kindLine<Content: View>(_ kind: String, @ViewBuilder _ content: () -> Content) -> some View {
        HStack(alignment: .top, spacing: 8) {
            RoundedRectangle(cornerRadius: 2).fill(calKindColor(kind)).frame(width: 4, height: 38)
            VStack(alignment: .leading, spacing: 2) { content() }
            Spacer(minLength: 0)
        }.padding(.vertical, 3)
    }
}
