import SwiftUI
import MhsCore

// Lunch (lunch.js), as in the Android app's LunchScreen.kt: the day's menu, your lunch time, and which friends
// share it. The menu and the day work signed out; your lunch needs your classes.

private struct LunchMenuItem { let name: String, kind: String }
private struct LunchMenuSection { let title: String?; let items: [LunchMenuItem] }
private struct LunchMenu {
    let date: String
    let available: Bool, error: String?, sections: [LunchMenuSection], source: String?
    init(date: String, _ o: JSON) {
        self.date = date
        available = o.bool("available"); error = o.str("error"); source = o.str("source")
        sections = o.objs("sections").map { s in
            LunchMenuSection(title: s.str("title"), items: s.objs("items").map { LunchMenuItem(name: $0.string("name"), kind: $0.string("kind")) })
        }
    }
}

private struct LunchFriend {
    let name: String
    let classes: [String: SchoolClass]?   // nil: they don't share their schedule with you
    let lunches: [Character: String]?     // friends who share only their lunch
    init(_ o: JSON) {
        name = o.string("name")
        classes = o.obj("classes").map { Bell.classes(from: $0) }
        lunches = o.obj("lunches").map { j in
            var m: [Character: String] = [:]
            for (k, v) in j where k.count == 1 { m[k.first!] = v as? String ?? "" }
            return m
        }
    }
    func lunchOn(_ letter: Character?) -> String? {
        guard let letter else { return nil }
        if let lunches { return lunches[letter] }
        return classes.flatMap { Bell.lunchFor($0, letter) }
    }
}

private struct LunchPeople { let signedIn: Bool; let classes: [String: SchoolClass]; let friends: [LunchFriend] }

/// The day the menu is for, and the menu's loader (which reads it).
@MainActor
private final class LunchMenuState: ObservableObject {
    var date = ""
    lazy var loader = Loader<LunchMenu> { [unowned self] f in
        let d = await self.date
        return LunchMenu(date: d, try await f.obj("/api/lunch?date=\(enc(d))"))
    }
}

struct LunchView: View {
    @Environment(\.site) private var c
    @EnvironmentObject var model: AppModel
    let go: (RootView.Screen) -> Void

    @StateObject private var menu = LunchMenuState()
    @StateObject private var people = Loader<LunchPeople> { f in
        let me = try await f.obj("/api/me").obj("user")
        if me == nil { return LunchPeople(signedIn: false, classes: [:], friends: []) }
        let classes = Bell.classes(from: try await f.obj("/api/classes"))
        let friends = try await f.maybe { try await f.obj("/api/friends").objs("friends").map(LunchFriend.init) } ?? []
        return LunchPeople(signedIn: true, classes: classes, friends: friends)
    }
    @StateObject private var actions = Actions()
    @State private var viewDate: CalDate?   // nil: today (or the next school day)

    var body: some View {
        if let cal = model.snap.calendar {
            TimelineView(.periodic(from: .now, by: 60)) { ctx in
                page(cal, SimpleMode.schoolNow(tz: cal.tz, offsetMs: model.snap.offsetMs, now: ctx.date).date)
            }
            .task { await people.reload() }
            .onChange(of: model.snap.signedIn) { Task { await people.reload() } }
        } else {
            SitePage { Muted("Connect to the internet once to get the school calendar.").padding(32) }
        }
    }

    private func shownDate(_ cal: SchoolCalendar, _ today: CalDate) -> CalDate {
        viewDate ?? (cal.dayInfo(today).schoolDay ? today : cal.nextSchoolDay(today) ?? today)
    }

    @ViewBuilder
    private func page(_ cal: SchoolCalendar, _ today: CalDate) -> some View {
        let shown = shownDate(cal, today)
        // (the loader reads the day from here, so its own first load is already for the right day)
        let _ = { menu.date = shown.description }()
        LoadedPage(loader: menu.loader, actions: actions, onSignIn: { go(.account) }) { m in
            content(cal, today, shown, m.date == shown.description ? m : nil)
        }
        .task(id: shown) { await load(shown.description) }
    }

    /// Loads the menu for `date` (again, if a tap changed the day while one was loading).
    private func load(_ date: String) async {
        for _ in 0..<100 {
            if menu.loader.value?.date == date || menu.date != date { return }
            await menu.loader.reload()
            if menu.loader.value?.date == date || menu.date != date { return }
            if menu.loader.error != nil && !menu.loader.loading { return }
            try? await Task.sleep(for: .milliseconds(100))
        }
    }

    @ViewBuilder
    private func content(_ cal: SchoolCalendar, _ today: CalDate, _ shown: CalDate, _ l: LunchMenu?) -> some View {
        let v = cal.dayInfo(shown)
        let bell = Bell(calendar: cal)
        VStack(alignment: .leading, spacing: 4) {
            Text("Lunch · \(shown.longText)").font(.system(size: 24, weight: .bold)).foregroundStyle(c.text)
            if viewDate == nil && shown != today { Muted("No school today: this is the next school day.", size: 13) }
            HStack(spacing: 8) {
                if v.schoolDay {
                    if let l = v.dayLetter { Badge(text: "Day \(l)", bg: c.primary, fg: c.onPrimary) }
                    Muted(TodayView.scheduleTitle(v.scheduleType, bell))
                } else { Muted(TodayView.noSchool(v)) }
            }
            FlowRow {
                if let p = cal.nextSchoolDay(shown, step: -1) { SecondaryButton("← Previous") { viewDate = p == today ? nil : p } }
                if let n = cal.nextSchoolDay(shown, step: 1) { SecondaryButton("Next →") { viewDate = n == today ? nil : n } }
                if viewDate != nil { SmallButton("Back to today") { viewDate = nil } }
            }.padding(.top, 6)
        }
        .frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity, alignment: .leading)

        SiteCard(title: "My lunch") { myLunch(bell, v) }

        SiteCard(title: "Menu") {
            if let l {
                if !l.available {
                    Muted(l.error == "not-configured" ? "The lunch menu is not set up on this site."
                          : l.error == "unavailable" ? "The menu service couldn't be reached. Try again in a few minutes."
                          : "No lunch menu is posted for this day.")
                } else {
                    ForEach(Array(l.sections.enumerated()), id: \.offset) { _, s in
                        VStack(alignment: .leading, spacing: 2) {
                            if let t = s.title { Strong(t, size: 16) }
                            ForEach(Array(s.items.enumerated()), id: \.offset) { _, it in
                                Text((it.kind == "note" ? "" : "• ") + it.name).font(.system(size: 14))
                                    .foregroundStyle(it.kind == "note" ? c.muted : c.text).fixedSize(horizontal: false, vertical: true)
                            }
                        }.padding(.bottom, 6)
                    }
                }
                if let src = l.source {
                    LinkButton("From the high school lunch menu (Health-e Pro)") {
                        if let u = URL(string: src), ["http", "https"].contains(u.scheme?.lowercased() ?? "") { model.webPage = WebPage(url: u) }
                        else { actions.say("That link can't be opened") }
                    }.padding(.leading, -6)
                    Muted("Prices and items can change.", size: 12)
                }
            } else {
                Muted("Loading…")
            }
        }
    }

    @ViewBuilder
    private func myLunch(_ bell: Bell, _ v: DayInfo) -> some View {
        if let p = people.value {
            if !p.signedIn {
                LinkButton("Sign in to see your lunch time and who you eat with") { go(.account) }.padding(.leading, -6)
            } else if !v.schoolDay || v.dayLetter == nil {
                Muted(v.schoolDay ? "The day letter isn't set, so your lunch can't be worked out." : "No school this day.")
            } else if let lunch = Bell.lunchFor(p.classes, v.dayLetter), let t = bell.lunchTimes(v.scheduleType, lunch) {
                Text("\(lunch) Lunch · \(Bell.formatTime(t.start)) – \(Bell.formatTime(t.end))")
                    .font(.system(size: 20, weight: .bold)).foregroundStyle(c.text)
                let buddies = p.friends.filter { $0.lunchOn(v.dayLetter) == lunch }.map(\.name)
                Muted(buddies.isEmpty ? "None of your friends share this lunch." : "With \(buddies.joined(separator: ", "))")
            } else {
                LinkButton("Pick your A, B or C lunch on My classes") { go(.classes) }.padding(.leading, -6)
            }
        } else {
            Muted(people.error ?? "Loading…")
        }
    }
}
