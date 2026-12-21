import SwiftUI
import MhsCore

/// Today, as in the Android app: the day and its letter, what's happening now, the schedule with your classes,
/// and the next two weeks. All from the saved copy, so it works offline.
struct TodayView: View {
    @Environment(\.site) private var c
    @EnvironmentObject var model: AppModel
    let go: (RootView.Screen) -> Void
    @State private var viewDate: CalDate? // nil: today (or the next school day on a day off)

    var body: some View {
        if let cal = model.snap.calendar {
            // a fresh "now" every 15 seconds, as the site does
            TimelineView(.periodic(from: .now, by: 15)) { ctx in
                page(cal, SimpleMode.schoolNow(tz: cal.tz, offsetMs: model.snap.offsetMs, now: ctx.date))
            }
        } else {
            SitePage {
                Muted(model.syncing ? "Getting the school calendar…" : "Connect to the internet once to get the school calendar.").padding(32)
            }
        }
    }

    @ViewBuilder
    private func page(_ cal: SchoolCalendar, _ now: SchoolNow) -> some View {
        let bell = Bell(calendar: cal)
        let todayInfo = cal.dayInfo(now.date)
        let shown = viewDate ?? (todayInfo.schoolDay ? now.date : cal.nextSchoolDay(now.date))
        SitePage {
            if let shown {
                let view = cal.dayInfo(shown)
                let isToday = shown == now.date
                dayHead(cal, bell, now, todayInfo, shown, view)
                if isToday && view.schoolDay { nowCard(bell, now, view) }
                scheduleCard(bell, now, view, isToday)
                weeksCard(cal, bell, now, shown)
                if !model.snap.signedIn {
                    SiteCard(title: "Your classes") {
                        Muted("Sign in to see your own classes, rooms and lunch in the schedule.")
                        SmallButton("Sign in") { go(.account) }.padding(.top, 2)
                    }
                }
            } else {
                Muted("There are no school days on the calendar yet.")
            }
        }
    }

    // MARK: the day's name, its letter, Previous / Next

    @ViewBuilder
    private func dayHead(_ cal: SchoolCalendar, _ bell: Bell, _ now: SchoolNow, _ todayInfo: DayInfo, _ shown: CalDate, _ v: DayInfo) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(shown.longText).font(.system(size: 26, weight: .bold)).foregroundStyle(c.text)
            HStack(spacing: 6) {
                if v.schoolDay {
                    if let l = v.dayLetter { Badge(text: "Day \(l)", bg: c.primary, fg: c.onPrimary) } else { Badge(text: "Day ?", bg: c.border, fg: c.muted) }
                    Muted(TodayView.scheduleTitle(v.scheduleType, bell), size: 15)
                } else { Muted(TodayView.noSchool(v), size: 15) }
            }
            if !todayInfo.schoolDay && shown != now.date { Notice("\(TodayView.noSchool(todayInfo)) today. Showing the next school day.") }
            if model.snap.signInEnded { Notice("Your session ended. Sign in again to see your classes.") { LinkButton("Sign in") { go(.account) } } }
            if v.schoolDay && v.dayLetter == nil { Notice("The day letter hasn't been set yet, so classes can't be matched to today.") }
            FlowRow {
                if let p = cal.nextSchoolDay(shown, step: -1) { SecondaryButton("← Previous") { set(p, now) } }
                if let n = cal.nextSchoolDay(shown, step: 1) { SecondaryButton("Next →") { set(n, now) } }
                if viewDate != nil { SmallButton("Back to today") { viewDate = nil } }
                LinkButton("Simple mode") { go(.simple) }
            }
        }
        .frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity, alignment: .leading)
    }

    private func set(_ d: CalDate, _ now: SchoolNow) { viewDate = d == now.date ? nil : d }

    static func scheduleTitle(_ key: String, _ bell: Bell) -> String {
        ["daily": "Daily schedule", "advisory": "Advisory day", "early_release": "Early release"][key] ?? bell.scheduleName(key)
    }
    static func noSchool(_ d: DayInfo) -> String { (d.reason == "weekend" ? "Weekend" : "No school") + (d.label.isEmpty ? "" : " – \(d.label)") }
    static func minutes(_ mins: Double) -> String {
        let n = max(1, Int((mins - 1e-9).rounded(.up)))
        return n >= 60 ? "\(n / 60) h \(n % 60) min" : "\(n) min"
    }

    // MARK: "what's happening now" (updateLive in the site's index.js)

    @ViewBuilder
    private func nowCard(_ bell: Bell, _ now: SchoolNow, _ v: DayInfo) -> some View {
        let (title, detail) = nowText(bell, now, v)
        SiteCard(highlight: true) {
            Text(title).font(.system(size: 20, weight: .bold)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true)
            if let detail { Muted(detail, size: 15) }
        }
    }

    private func nowText(_ bell: Bell, _ now: SchoolNow, _ v: DayInfo) -> (String, String?) {
        let classes = model.snap.classes
        let periods = bell.periods(v.scheduleType)
        let t = Bell.formatTime
        func room(_ k: SchoolClass) -> String { k.room.isEmpty ? "" : " (Rm \(k.room))" }
        func nameFor(_ p: Period?) -> String? {
            guard let p, let k = Bell.classFor(classes, v.dayLetter, p) else { return nil }
            if Bell.outOfSchool(k) { return "out of school (\(k.name))" }
            if p.advisory && k.name == "Advisory" { return k.room.isEmpty ? nil : "Rm \(k.room)" }
            return k.name + room(k)
        }
        func periodText(_ p: Period) -> String { p.label + (nameFor(p).map { " – \($0)" } ?? "") }
        func off(_ p: Period) -> Bool { Bell.outOfSchool(Bell.classFor(classes, v.dayLetter, p)) }
        func backFor(_ from: Int) -> Period? { periods.dropFirst(from).first { !off($0) } }
        switch bell.currentPeriod(v.scheduleType, minutes: now.minutes) {
        case .inClass(let p, let left, let next):
            let lunch = bell.isLunchPeriod(v.scheduleType, p) ? Bell.lunchFor(classes, v.dayLetter) : nil
            let eating = lunch.flatMap { bell.atLunch(v.scheduleType, $0, minutes: now.minutes) }
            if off(p) {
                let back = backFor((periods.firstIndex(of: p) ?? periods.count) + 1)
                return ("Out of school (\(Bell.classFor(classes, v.dayLetter, p)?.name ?? ""))",
                        back.map { "Back for \(periodText($0)) at \(t($0.start))" } ?? "Nothing else today")
            }
            if let eating, let lunch {
                return ("\(lunch) Lunch · \(TodayView.minutes(eating)) left",
                        eating < left ? "Then back to \(periodText(p)) until \(t(p.end))" : next.map { "Next: \(periodText($0)) at \(t($0.start))" })
            }
            let inNote = p.note.flatMap { now.minutes < Double(Bell.toMinutes($0.end)) ? "\($0.text) until \(t($0.end))" : nil }
            let parts = [inNote, nameFor(p), next.map { "Next: \(periodText($0)) at \(t($0.start))" } ?? "Last period of the day"].compactMap { $0 }
            return ("\(p.label) · \(TodayView.minutes(left)) left", parts.joined(separator: " · "))
        case .beforeSchool(let next, let until):
            if off(next), let late = backFor(periods.firstIndex(of: next) ?? 0) {
                return ("Your day starts at \(t(late.start)) (in \(TodayView.minutes(Double(Bell.toMinutes(late.start)) - now.minutes)))", "First up: \(periodText(late))")
            }
            return ("School starts at \(t(next.start)) (in \(TodayView.minutes(until)))", "First up: \(periodText(next))")
        case .passing(let next, let until):
            return ("Passing period · \(next.label) starts in \(TodayView.minutes(until))", "Next: \(periodText(next)) at \(t(next.start))")
        case .afterSchool:
            return ("School's out for today", "Use “Next →” to see the next school day.")
        }
    }

    // MARK: the schedule, with your classes

    @ViewBuilder
    private func scheduleCard(_ bell: Bell, _ now: SchoolNow, _ v: DayInfo, _ isToday: Bool) -> some View {
        let classes = model.snap.classes
        SiteCard(title: "Schedule") {
            if !v.schoolDay { Muted(TodayView.noSchool(v)) } else {
                if v.dayLetter != nil && classes.isEmpty {
                    if model.snap.signedIn { Muted("No classes yet: add them on mhstoday.com (My classes). They show up here.", size: 13) }
                    else { LinkButton("Sign in to see your own classes here") { go(.account) } }
                }
                let cur: Period? = isToday ? { if case .inClass(let p, _, _) = bell.currentPeriod(v.scheduleType, minutes: now.minutes) { return p } else { return nil } }() : nil
                ForEach(Array(bell.periods(v.scheduleType).enumerated()), id: \.offset) { _, p in
                    HStack(alignment: .top, spacing: 0) {
                        VStack(alignment: .leading, spacing: 1) {
                            Strong(p.label, size: 14)
                            Muted("\(Bell.formatTime(p.start)) – \(Bell.formatTime(p.end))", size: 12)
                            if let n = p.note { Muted("\(n.text) until \(Bell.formatTime(n.end))", size: 11) }
                        }.frame(width: 134, alignment: .leading)
                        VStack(alignment: .leading, spacing: 1) { classCell(bell, p, v) }.frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .padding(6).background(p == cur ? c.current : .clear, in: RoundedRectangle(cornerRadius: 8))
                }
            }
        }
    }

    private static func isClassPeriod(_ p: Period) -> Bool { p.hour != nil || p.advisory || (p.block.map { Bell.blockKeys.contains($0) } ?? false) }

    @ViewBuilder
    private func classCell(_ bell: Bell, _ p: Period, _ v: DayInfo) -> some View {
        let classes = model.snap.classes
        let k = Bell.classFor(classes, v.dayLetter, p)
        let key = Bell.periodBlock(p, v.dayLetter)
        let block = Classes.blockInfo(key)
        if !TodayView.isClassPeriod(p) {
            if let i = p.info { Muted(i, size: 13) }
        } else if p.advisory {
            if let k {
                Strong(k.name + (k.room.isEmpty ? "" : " · Rm \(k.room)"), size: 15)
                if !k.teacher.isEmpty { Muted(k.teacher, size: 13) }
            } else { Muted("Advisory", size: 14) }
        } else if let k, Bell.outOfSchool(k) {
            HStack(spacing: 6) { Dot(color: block?.color); Strong("Out of school", size: 15) }
            Muted("\(block?.label ?? "") · \(k.name)", size: 13)
        } else if let k, key != nil {
            HStack(alignment: .firstTextBaseline, spacing: 6) { Dot(color: block?.color); Strong(k.name + (k.room.isEmpty ? "" : " · Rm \(k.room)"), size: 15) }
            Muted([block?.label, k.teacher.isEmpty ? nil : k.teacher].compactMap { $0 }.joined(separator: " · "), size: 13)
            if bell.isLunchPeriod(v.scheduleType, p), let lunch = Bell.lunchFor(classes, v.dayLetter), let t = bell.lunchTimes(v.scheduleType, lunch) {
                Muted("\(lunch) Lunch \(Bell.formatTime(t.start)) – \(Bell.formatTime(t.end))", size: 13)
            }
        } else if let block {
            HStack(spacing: 6) { Dot(color: block.color); Muted(model.snap.signedIn && !classes.isEmpty ? "\(block.label): not set." : block.label, size: 13) }
        }
    }

    // MARK: two weeks at a glance, Monday to Friday; a school day opens its schedule

    @ViewBuilder
    private func weeksCard(_ cal: SchoolCalendar, _ bell: Bell, _ now: SchoolNow, _ shown: CalDate) -> some View {
        let today = now.date
        let wd = today.weekday // 1 = Monday ... 7 = Sunday
        let monday = today.plusDays(wd == 7 ? 1 : wd == 6 ? 2 : 1 - wd)
        SiteCard(title: "Next 2 weeks") {
            ForEach(0..<2, id: \.self) { week in
                HStack(spacing: 4) {
                    ForEach(0..<5, id: \.self) { i in
                        let d = monday.plusDays(week * 7 + i)
                        let v = cal.dayInfo(d)
                        let note = v.schoolDay ? (v.scheduleType == "daily" ? "" : ["advisory": "Advisory", "early_release": "Early rel."][v.scheduleType] ?? bell.scheduleName(v.scheduleType))
                            : (v.label.isEmpty ? "No school" : v.label)
                        let bg: Color = d == shown ? c.primary : d == today ? c.current : !v.schoolDay ? c.border : .clear
                        let fg = d == shown ? c.onPrimary : c.text
                        Button { if v.schoolDay { set(d, now) } } label: {
                            VStack(spacing: 1) {
                                Text("\(["Mon", "Tue", "Wed", "Thu", "Fri"][i]) \(d.ymd.month)/\(d.ymd.day)").font(.system(size: 11)).foregroundStyle(fg.opacity(d < today ? 0.5 : 0.8)).lineLimit(1).minimumScaleFactor(0.8)
                                Text(v.schoolDay ? (v.dayLetter.map(String.init) ?? "?") : "–").font(.system(size: 18, weight: .bold)).foregroundStyle(fg.opacity(d < today ? 0.5 : 1))
                                Text(note.isEmpty ? " " : note).font(.system(size: 10)).foregroundStyle(fg.opacity(0.7)).lineLimit(1).minimumScaleFactor(0.7)
                            }
                            .padding(.vertical, 6).padding(.horizontal, 2).frame(maxWidth: .infinity)
                            .background(bg, in: RoundedRectangle(cornerRadius: 8)).contentShape(Rectangle())
                        }.buttonStyle(.plain).disabled(!v.schoolDay)
                    }
                }
            }
        }
    }
}
