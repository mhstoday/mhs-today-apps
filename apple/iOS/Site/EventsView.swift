import SwiftUI
import MhsCore

// Events (the site's events.js), as in the Android app's ui/site/EventsScreen.kt: everything you can see,
// a kind filter, a form to add one, sign-up lists, and editing your own. Built into the app.

/// An event from /api/events (Event in the Android app's data/Models.kt).
struct EventsItem: Sendable {
    struct Signup: Sendable { let count: Int, limit: Int, me: Bool, people: [String] }
    struct Repeat: Sendable { let days: [Int], until: String, skipNoSchool: Bool }
    let id: String, title: String, date: String, endDate: String?, time: String?, endTime: String?
    let location: String?, category: String?, description: String?, visibility: String?
    let groupId: String?, groupName: String?
    let by: String? // nil: signed out (no names)
    let signedIn: Bool, own: Bool, mine: Bool, hidden: Bool
    let `repeat`: Repeat?
    let next: String?
    let signup: Signup?
    let invitees: [String]

    /// Multi-day events end on endDate; repeating ones on their last week.
    var end: String { self.repeat?.until ?? endDate ?? date }

    init(_ o: JSON) {
        let g = o.obj("group"), r = o.obj("repeat"), s = o.obj("signup")
        id = o.string("id"); title = o.string("title"); date = o.string("date"); endDate = o.str("endDate")
        time = o.str("time"); endTime = o.str("endTime"); location = o.str("location"); category = o.str("category")
        description = o.str("description"); visibility = o.str("visibility"); groupId = g?.str("id"); groupName = g?.str("name")
        by = o.str("by"); signedIn = o["by"] != nil; own = o.bool("own"); mine = o.bool("mine"); hidden = o.bool("hidden")
        self.repeat = r.map { r in
            Repeat(days: (r["days"] as? [Any])?.compactMap { ($0 as? NSNumber)?.intValue } ?? [], until: r.string("until"),
                   skipNoSchool: r.has("skipNoSchool") ? r.bool("skipNoSchool") : true)
        }
        next = o.str("next")
        signup = s.map { Signup(count: $0.int("count") ?? 0, limit: $0.int("limit") ?? 0, me: $0.bool("me"), people: $0.objs("people").map { $0.string("name") }) }
        invitees = o.objs("invitees").map { $0.string("name") }
    }
}

private struct LedGroup: Sendable { let id: String, name: String, approved: Bool }
private struct Me: Sendable { let canPostEvents: Bool }
private struct Pal: Sendable { let id: String, name: String }
private struct EventsData: Sendable {
    let me: Me?, events: [EventsItem], led: [LedGroup], friends: [Pal]

    @MainActor
    static func load(_ f: Fetch) async throws -> EventsData {
        let me = try await f.obj("/api/me").obj("user").map { Me(canPostEvents: $0.bool("canPostEvents")) }
        let events = try await f.arr("/api/events").map(EventsItem.init)
        let led = try await f.maybe {
            try await f.arr("/api/groups").filter { ["leader", "advisor"].contains($0.string("myRole")) }
                .map { LedGroup(id: $0.string("id"), name: $0.string("name"), approved: $0.bool("approved")) }
        } ?? []
        let friends = try await f.maybe { try await f.obj("/api/friends").objs("friends").map { Pal(id: $0.string("id"), name: $0.string("name")) } } ?? []
        return EventsData(me: me, events: events, led: led, friends: friends)
    }
}

struct EventsView: View {
    @Environment(\.site) private var c
    @EnvironmentObject var model: AppModel
    let go: (RootView.Screen) -> Void
    @StateObject private var loader = Loader<EventsData> { f in try await EventsData.load(f) }
    @StateObject private var actions = Actions()
    @State private var kind = ""
    @State private var pastOpen = false
    @State private var addOpen = false

    var body: some View {
        let today = AssignmentsFmt.today(model.snap)
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
            page(d, today)
        }
        .onChange(of: model.snap.signedIn) { _, _ in Task { await loader.reload() } }
    }

    private var reload: () async -> Void { { [loader] in await loader.reload() } }

    @ViewBuilder
    private func page(_ d: EventsData, _ today: String) -> some View {
        PageTitle(text: "Events")
        if let me = d.me {
            SiteCard(title: "Add an event", asideLabel: addOpen ? "Close" : "Open", aside: { addOpen.toggle() }) {
                if addOpen {
                    AddEventForm(me: me, led: d.led, friends: d.friends, today: today, actions: actions, reload: reload) { addOpen = false }
                }
            }
        }
        FlowRow(spacing: 6) {
            EventsChip(text: "All", on: kind.isEmpty) { kind = "" }
            ForEach(AssignmentsFmt.categories, id: \.key) { k in EventsChip(text: k.label, on: kind == k.key) { kind = kind == k.key ? "" : k.key } }
        }
        .frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity, alignment: .leading)

        let shown = kind.isEmpty ? d.events : d.events.filter { $0.category == kind }
        let upcoming = shown.filter { $0.end >= today }
        let past = Array(shown.filter { $0.end < today }.reversed())
        SiteCard(title: "Coming up") {
            if upcoming.isEmpty {
                Muted(kind.isEmpty ? "No upcoming events yet." : "No upcoming \(AssignmentsFmt.categoryLabel(kind)?.lowercased() ?? kind) events.")
            }
            ForEach(Array(upcoming.enumerated()), id: \.element.id) { i, e in
                if i > 0 { Divider1() }
                EventsRow(e: e, today: today, actions: actions, reload: reload, go: go)
            }
        }
        if !past.isEmpty {
            SiteCard(title: "Past events", asideLabel: pastOpen ? "Hide" : "Show (\(past.count))", aside: { pastOpen.toggle() }) {
                if pastOpen {
                    ForEach(Array(past.enumerated()), id: \.element.id) { i, e in
                        if i > 0 { Divider1() }
                        EventsRow(e: e, today: today, actions: actions, reload: reload, go: go)
                    }
                }
            }
        }
    }
}

/// A filter chip (Android's FilterChip).
struct EventsChip: View {
    @Environment(\.site) private var c
    let text: String, on: Bool, action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 4) {
                if on { Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)) }
                Text(text).font(.system(size: 14, weight: .medium))
            }
            .foregroundStyle(on ? c.onPrimary : c.text)
            .padding(.horizontal, 12).frame(height: 32)
            .background(on ? c.primary : c.card, in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(on ? c.primary : c.border, lineWidth: 1))
            .contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}

/// One event: what, when, where, sign-ups, and Report / Edit / Delete (EventRow in EventsScreen.kt).
struct EventsRow: View {
    @Environment(\.site) private var c
    let e: EventsItem, today: String
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    let go: (RootView.Screen) -> Void
    @State private var edit = false

    var body: some View {
        let cat = AssignmentsFmt.categoryLabel(e.category)
        let vis = e.visibility == "group" ? "Group members" : e.visibility == "private" ? "Private" : nil
        VStack(alignment: .leading, spacing: 3) {
            Strong(e.title, size: 16)
            if cat != nil || e.hidden || vis != nil {
                HStack(spacing: 4) {
                    if let cat, let k = e.category { AssignmentsKindBadge(kind: k, text: cat) }
                    if e.hidden { Badge(text: "Hidden (reported)", bg: c.danger, fg: c.card) }
                    if let vis { Badge(text: vis, bg: c.border, fg: c.text) }
                }
            }
            Muted([AssignmentsFmt.eventWhen(e, today), e.location, e.groupName, e.by.map { "added by \($0)" }].compactMap { $0 }.joined(separator: " · "), size: 13)
            if let d = e.description { AssignmentsSmall(text: d) }
            if !e.invitees.isEmpty { Muted("Invited: \(e.invitees.joined(separator: ", "))", size: 13) }
            if let s = e.signup {
                FlowRow(spacing: 8) {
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
                FlowRow(spacing: 4) {
                    if e.signedIn && !e.own { ReportLink(kind: "event", id: e.id, what: "\"\(e.title)\"", actions: actions) }
                    if e.mine {
                        LinkButton("Edit") { edit = true }
                        DeleteLink(question: "Delete \"\(e.title)\"?", actions: actions, reload: reload) { try await Site.send("DELETE", "/api/events/\(e.id)") }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, 6)
        .sheet(isPresented: $edit) {
            EditEventSheet(e: e, actions: actions, onDone: { edit = false; await reload() }, onCancel: { edit = false })
                .environment(\.site, c)
        }
    }
}

private struct EditEventSheet: View {
    let e: EventsItem
    @ObservedObject var actions: Actions
    let onDone: () async -> Void
    let onCancel: () -> Void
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

    init(e: EventsItem, actions: Actions, onDone: @escaping () async -> Void, onCancel: @escaping () -> Void) {
        self.e = e; self.actions = actions; self.onDone = onDone; self.onCancel = onCancel
        _title = State(initialValue: e.title); _date = State(initialValue: e.date); _time = State(initialValue: e.time ?? "")
        _until = State(initialValue: e.repeat?.until ?? ""); _endDate = State(initialValue: e.endDate ?? "")
        _endTime = State(initialValue: e.endTime ?? ""); _location = State(initialValue: e.location ?? "")
        _category = State(initialValue: e.category ?? "school")
        _limit = State(initialValue: e.signup.flatMap { $0.limit > 0 ? String($0.limit) : nil } ?? "")
        _description = State(initialValue: e.description ?? "")
    }

    var body: some View {
        AssignmentsFormSheet(title: "Edit \"\(e.title)\"", busy: actions.busy, onCancel: onCancel, onSave: save) {
            AssignmentsText(label: "Title", text: $title)
            AssignmentsDateField(label: e.repeat != nil ? "First day" : "Date", ymd: $date)
            AssignmentsTimeField(label: "Starts (optional)", hhmm: $time)
            if e.repeat != nil { AssignmentsDateField(label: "Repeats until", ymd: $until) }
            else { AssignmentsDateField(label: "Ends on (optional, for several days)", ymd: $endDate, optional: true) }
            AssignmentsTimeField(label: "Ends (optional)", hhmm: $endTime)
            AssignmentsText(label: "Where (optional)", text: $location)
            Choice(label: "Kind", options: AssignmentsFmt.categories, value: $category)
            if e.signup != nil { AssignmentsText(label: "Sign-up limit (empty = no limit)", text: $limit, max: 3, number: true) }
            AssignmentsText(label: "Details (optional)", text: $description, max: 500, lines: 3)
        }
    }

    private func save() {
        var body: JSON = ["title": title, "date": date, "time": time, "endTime": endTime, "location": location,
                          "category": category, "description": description]
        body["endDate"] = e.repeat != nil || endDate.isEmpty ? NSNull() : endDate
        body["repeat"] = e.repeat.map { r -> Any in ["days": r.days, "until": until, "skipNoSchool": r.skipNoSchool] as JSON } ?? NSNull()
        if e.signup != nil { body["signup"] = ["limit": Int(limit) ?? 0] as JSON }
        let id = e.id
        actions.run("Event updated", then: onDone) { try await Site.send("PUT", "/api/events/\(id)", body) }
    }
}

private struct AddEventForm: View {
    @Environment(\.site) private var c
    let me: Me, led: [LedGroup], friends: [Pal], today: String
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    let close: () -> Void
    private let options: [(key: String, label: String)]
    @State private var visibility: String
    @State private var group: String
    @State private var title = ""
    @State private var date: String
    @State private var time = ""
    @State private var endDate = ""
    @State private var endTime = ""
    @State private var location = ""
    @State private var category = "school"
    @State private var description = ""
    @State private var signup = false
    @State private var limit = ""
    @State private var repeatOn = false
    @State private var days: [Int] = []
    @State private var until = ""
    @State private var skip = true
    @State private var invite: Set<String> = []

    init(me: Me, led: [LedGroup], friends: [Pal], today: String, actions: Actions, reload: @escaping () async -> Void, close: @escaping () -> Void) {
        self.me = me; self.led = led; self.friends = friends; self.today = today; self.actions = actions; self.reload = reload; self.close = close
        let canPublic = me.canPostEvents || led.contains { $0.approved }
        var o: [(key: String, label: String)] = []
        if canPublic { o.append(("public", "Everyone")) }
        if !led.isEmpty { o.append(("group", "Members of a group I lead")) }
        o.append(("private", "Only friends I invite"))
        options = o
        let v = o[0].key
        _visibility = State(initialValue: v)
        _group = State(initialValue: v == "public" && me.canPostEvents ? "" : led.first?.id ?? "")
        _date = State(initialValue: today)
    }

    var body: some View {
        let visBinding = Binding<String>(get: { visibility }, set: { v in
            visibility = v
            if v == "group" && group.isEmpty { group = led.first?.id ?? "" }
        })
        let limitText = Binding<String>(get: { limit }, set: { limit = $0 })
        VStack(alignment: .leading, spacing: 10) {
            if !me.canPostEvents {
                Muted(led.contains { $0.approved }
                      ? "You can post events for everyone for the groups you lead. Other events for everyone come from admins and verified people."
                      : "Events for everyone are posted by admins, verified people and leaders of approved groups. You can still make private events for your friends.",
                      size: 13)
            }
            Choice(label: "Who can see it", options: options, value: visBinding)
            if visibility != "private" && !led.isEmpty {
                Choice(label: "Group", options: (visibility == "public" && me.canPostEvents ? [("", "No group")] : [])
                       + led.map { ($0.id, $0.name + ($0.approved ? "" : " (waiting for approval)")) }, value: $group)
            }
            AssignmentsText(label: "Title", text: $title)
            HStack(alignment: .bottom, spacing: 8) {
                AssignmentsDateField(label: "Date", ymd: $date)
                AssignmentsTimeField(label: "Starts", hhmm: $time)
            }
            HStack(alignment: .bottom, spacing: 8) {
                AssignmentsDateField(label: "Ends on", ymd: $endDate, optional: true)
                AssignmentsTimeField(label: "Ends", hhmm: $endTime)
            }
            AssignmentsText(label: "Where (optional)", text: $location)
            if visibility == "private" || group.isEmpty { Choice(label: "Kind", options: AssignmentsFmt.categories, value: $category) }
            AssignmentsText(label: "Details (optional)", text: $description, max: 500, lines: 2)
            CheckRow(label: "Repeats every week (meetings, practices)", on: Binding(get: { repeatOn }, set: { on in
                repeatOn = on
                if on && days.isEmpty, let wd = AssignmentsFmt.weekday(date) { days.append(wd) }
                if on && until.isEmpty { until = AssignmentsFmt.addDays(date, 56) }
            }))
            if repeatOn {
                FlowRow(spacing: 4) {
                    ForEach([1, 2, 3, 4, 5, 6, 0], id: \.self) { wd in
                        EventsChip(text: AssignmentsFmt.weekdayShort[wd], on: days.contains(wd)) {
                            if let i = days.firstIndex(of: wd) { days.remove(at: i) } else { days.append(wd) }
                        }
                    }
                }
                AssignmentsDateField(label: "Until", ymd: $until)
                CheckRow(label: "Skip days with no school", on: $skip)
            }
            Toggle(isOn: $signup) { AssignmentsSmall(text: "Sign-up list") }.tint(c.primary)
            if signup { AssignmentsText(label: "Sign-up limit (empty = no limit)", text: limitText, max: 3, number: true) }
            if visibility == "private" {
                Strong("Invite", size: 15)
                if friends.isEmpty { Muted("Add friends to invite them.", size: 13) }
                ForEach(friends, id: \.id) { f in
                    CheckRow(label: f.name, on: Binding(get: { invite.contains(f.id) }, set: { if $0 { invite.insert(f.id) } else { invite.remove(f.id) } }))
                }
            }
            SmallButton("Add event", enabled: !title.trimmingCharacters(in: .whitespaces).isEmpty && !date.isEmpty && !actions.busy, action: add)
        }
    }

    private func add() {
        var body: JSON = ["title": title, "date": date, "time": time, "description": description, "visibility": visibility,
                          "endDate": endDate.isEmpty ? NSNull() : endDate, "endTime": endTime, "location": location]
        body["repeat"] = repeatOn ? ["days": days, "until": until, "skipNoSchool": skip] as JSON : NSNull()
        body["groupId"] = visibility == "private" || group.isEmpty ? NSNull() : group
        body["signup"] = signup ? ["limit": Int(limit) ?? 0] as JSON : NSNull()
        if group.isEmpty || visibility == "private" { body["category"] = category }
        if visibility == "private" { body["invitees"] = friends.map(\.id).filter { invite.contains($0) } }
        actions.run("Event added", then: { title = ""; description = ""; location = ""; close(); await reload() }) {
            try await Site.send("POST", "/api/events", body)
        }
    }
}
