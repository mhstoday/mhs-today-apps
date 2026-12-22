import SwiftUI
import UIKit
import MhsCore

/// Your profile (account.js, the Android app's ProfileScreen): profile, My classes, privacy, calendar links,
/// school calendars, and your account.
struct ProfileView: View {
    let go: (RootView.Screen) -> Void

    @StateObject private var loader = Loader<ProfileData> { f in
        guard let user = ProfileUser(try await f.obj("/api/me").obj("user")) else { throw SiteError.notSignedIn }
        let feeds = try await f.maybe { try await f.obj("/api/me/calendar") }
        let sc = try await f.maybe { try await f.obj("/api/me/school-calendars") }
        return ProfileData(
            user: user, feeds: feeds.flatMap { ProfileData.feeds($0) }, feedsBoth: feeds?.bool("bothInUse") == true,
            schoolCals: (sc?.objs("calendars") ?? []).map {
                ProfileSchoolCal(id: $0.string("id"), label: $0.string("label"), name: $0.string("name"), on: $0.bool("on"),
                                 events: $0.int("events") ?? 0, updated: $0.has("updated"))
            },
            schoolCalsOn: sc?.bool("enabled") == true)
    }
    @StateObject private var actions = Actions()
    @State private var section = ProfileView.firstSection

    /// Debug builds can start on a section (`-section calendar`), for simulator screenshots.
    private static var firstSection: String {
        #if DEBUG
        if let s = UserDefaults.standard.string(forKey: "section") { return s }
        #endif
        return "profile"
    }

    var body: some View {
        if section == "classes" {
            // My classes, with the name and the section chips on top (as on Android)
            EditClassesPage(go: go, header: loader.value.map { AnyView(ProfileHeader(user: $0.user, section: $section)) })
                .task { if loader.value == nil { await loader.reload() } } // the name and chips need the profile
        } else {
            LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
                ProfileHeader(user: d.user, section: $section)
                switch section {
                case "privacy": ProfilePrivacyCard(u: d.user, actions: actions, reload: reload)
                case "calendar":
                    ProfileCalendarLinksCard(d: d, actions: actions, reload: reload)
                    if d.schoolCalsOn && !d.schoolCals.isEmpty { ProfileSchoolCalsCard(cals: d.schoolCals, actions: actions, reload: reload) }
                    SiteCard(title: "Notifications") {
                        Muted("Reminders come from the site's notifications, which work in a browser (mhstoday.com → Profile → Notifications). The app can't get them without a change on the site.", size: 13)
                    }
                case "account": ProfileAccountCard(u: d.user, actions: actions, go: go)
                default: ProfileCard(u: d.user, actions: actions, reload: reload).id(d.user)
                }
            }
        }
    }

    private func reload() async { await loader.reload() }
}

/// The name and the section chips, on top of every section.
private struct ProfileHeader: View {
    @Environment(\.site) private var c
    let user: ProfileUser
    @Binding var section: String

    private var tabs: [(key: String, label: String)] {
        [("profile", "Profile"), ("classes", "My classes")] + (user.teacher ? [] : [("privacy", "Privacy")]) + [("calendar", "Calendar"), ("account", "Account")]
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 12) {
                ProfileAvatarView(name: user.name, emoji: user.emoji, color: user.color, size: 56)
                VStack(alignment: .leading, spacing: 2) {
                    Strong(user.name, size: 22)
                    let sub = [user.pronouns.isEmpty ? nil : user.pronouns, user.grade.map { "\($0)th grade" }].compactMap { $0 }.joined(separator: " · ")
                    Muted(sub.isEmpty ? "Your profile" : sub)
                }
            }
            FlowRow(spacing: 6) {
                ForEach(tabs, id: \.key) { t in
                    let on = section == t.key
                    Button { section = t.key } label: {
                        HStack(spacing: 4) {
                            if on { Image(systemName: "checkmark").font(.system(size: 12, weight: .bold)) }
                            Text(t.label).font(.system(size: 14, weight: .medium))
                        }
                        .foregroundStyle(c.text).padding(.horizontal, 12).frame(height: 32)
                        .background(on ? c.border : .clear, in: RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).stroke(on ? .clear : c.muted.opacity(0.6), lineWidth: 1))
                        .contentShape(Rectangle())
                    }.buttonStyle(.plain)
                }
            }
        }
        .padding(.vertical, 4).frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Text cut to `max` characters.
@MainActor private func limited(_ b: Binding<String>, _ max: Int) -> Binding<String> {
    Binding(get: { b.wrappedValue }, set: { b.wrappedValue = String($0.prefix(max)) })
}

// MARK: Profile

private struct ProfileCard: View {
    @Environment(\.site) private var c
    let u: ProfileUser
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var name: String
    @State private var pronouns: String
    @State private var grade: String
    @State private var bio: String
    @State private var interests: String
    @State private var color: String
    @State private var emoji: String

    init(u: ProfileUser, actions: Actions, reload: @escaping () async -> Void) {
        self.u = u; self.actions = actions; self.reload = reload
        _name = State(initialValue: u.name); _pronouns = State(initialValue: u.pronouns)
        _grade = State(initialValue: u.grade.map(String.init) ?? ""); _bio = State(initialValue: u.bio)
        _interests = State(initialValue: u.interests.joined(separator: ", "))
        _color = State(initialValue: u.color); _emoji = State(initialValue: u.emoji)
    }

    private static let grades: [(key: String, label: String)] = [("", "Not set"), ("9", "9th"), ("10", "10th"), ("11", "11th"), ("12", "12th")]

    var body: some View {
        let locked = u.profileLocked
        SiteCard(title: "Profile") {
            if locked { Notice("An admin has locked your profile, so it can't be changed right now.") }
            HStack(spacing: 10) {
                ProfileAvatarView(name: name, emoji: emoji, color: color, size: 48)
                Muted(u.teacher ? "This is how students and other teachers see you." : "This is how friends see you.", size: 13)
            }
            Field(label: u.teacher ? "Display name (shown to students in your classes and groups)" : "Name (shown to friends)", text: limited($name, 60))
            small("Color")
            FlowRow(spacing: 6, lineSpacing: 6) {
                ForEach(ProfileAvatar.colors, id: \.key) { col in
                    Button { color = col.key } label: {
                        Circle().fill(Color(hex: col.hex)).frame(width: 32, height: 32)
                            .overlay(Circle().stroke(col.key == color ? c.text : .clear, lineWidth: 3))
                    }.buttonStyle(.plain).disabled(locked).accessibilityLabel(col.key)
                }
            }
            small("Picture")
            FlowRow(spacing: 4, lineSpacing: 4) {
                ForEach([""] + ProfileAvatar.emojis, id: \.self) { e in
                    Button { emoji = e } label: {
                        Text(e.isEmpty ? "Aa" : e).font(.system(size: e.isEmpty ? 13 : 20)).foregroundStyle(c.text)
                            .frame(width: 36, height: 36).background(e == emoji ? c.border : .clear, in: Circle())
                    }.buttonStyle(.plain).disabled(locked)
                }
            }
            Muted("A profile photo can be uploaded on mhstoday.com (an admin approves it).", size: 12)
            Field(label: "Pronouns (optional)", text: limited($pronouns, 30))
            if !u.teacher { Choice(label: "Grade", options: Self.grades, value: $grade) }
            Field(label: "Bio (optional, shown to friends and groups) · \(bio.unicodeScalars.count)/160",
                  text: Binding(get: { bio }, set: { v in if v.unicodeScalars.count <= 160 { bio = String(v.prefix(400)) } }), lines: 2)
            Field(label: "Interests (up to 5, separated by commas)", text: limited($interests, 140))
            SmallButton("Save profile", enabled: !locked && !actions.busy && !name.trimmingCharacters(in: .whitespaces).isEmpty) { save() }
                .padding(.top, 4)
        }
    }

    private func small(_ t: String) -> some View { Text(t).font(.system(size: 14)).foregroundStyle(c.text) }

    private func save() {
        let list = interests.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if list.count > 5 { actions.say("Pick up to 5 interests."); return }
        let body: JSON = ["name": name, "grade": grade.isEmpty ? NSNull() : grade, "bio": bio, "pronouns": pronouns,
                          "interests": list, "avatar": ["color": color, "emoji": emoji]]
        actions.run("Profile saved", then: reload) { try await Site.send("PUT", "/api/me", body) }
    }
}

// MARK: Privacy

private struct ProfilePrivacyCard: View {
    @Environment(\.site) private var c
    let u: ProfileUser
    @ObservedObject var actions: Actions
    let reload: () async -> Void

    private static let shareOptions: [(key: String, label: String)] = [("full", "Classes + lunch"), ("lunch", "Lunch only"), ("none", "Nothing")]

    private func put(_ body: JSON, _ done: String) { actions.run(done, then: reload) { try await Site.send("PUT", "/api/me", body) } }

    var body: some View {
        SiteCard(title: "Privacy") {
            row("Share my schedule with friends", u.shareSchedule) {
                put(["shareSchedule": $0], $0 ? "Friends can see your schedule" : "Your schedule is hidden from all friends")
            }
            Choice(label: "What friends see", options: Self.shareOptions,
                   value: Binding(get: { u.shareDefault }, set: { v in
                       let what = ["full": "classes + lunch", "lunch": "lunch only", "none": "nothing"][v] ?? v
                       put(["shareDefault": v], "Friends now see \(what) unless you picked something else for them")
                   }))
            Muted("Used for every friend, unless you pick something else for them on the site's Friends page.", size: 12)
            row("People can find me by name", u.searchable) {
                put(["searchable": $0], $0 ? "People can find you by name" : "You no longer show up in name search")
            }
            Strong("People you may know", size: 15).padding(.top, 4)
            row("Show me people I may know", u.suggestShow) {
                put(["suggest": ["show": $0]], $0 ? "You'll see people you may know" : "People you may know is hidden")
            }
            row("Suggest me to friends of my friends", u.suggestViaFriends) { put(["suggest": ["viaFriends": $0]], "Saved") }
            row("Suggest me to people in two or more of my classes", u.suggestViaClasses) { put(["suggest": ["viaClasses": $0]], "Saved") }
            if u.hiddenSuggestions > 0 {
                HStack {
                    Muted("You hid \(u.hiddenSuggestions) \(u.hiddenSuggestions == 1 ? "person" : "people") from your suggestions.", size: 13)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    LinkButton("Show them again") {
                        actions.run("People you hid can be suggested again", then: reload) { try await Site.send("DELETE", "/api/friends/suggestions/hidden") }
                    }
                }
            }
        }
    }

    private func row(_ label: String, _ on: Bool, _ change: @escaping (Bool) -> Void) -> some View {
        Toggle(isOn: Binding(get: { on }, set: change)) {
            Text(label).font(.system(size: 15)).foregroundStyle(c.text)
        }.tint(c.primary)
    }
}

// MARK: Calendar

private struct ProfileCalendarLinksCard: View {
    @Environment(\.site) private var c
    let d: ProfileData
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var renew = false
    @State private var off = false

    var body: some View {
        SiteCard(title: "Calendar links") {
            if let feeds = d.feeds, let first = feeds.first {
                if d.feedsBoth {
                    Notice("Your calendar app is fetching both option 1 and option 2, so things show up twice. Remove one of them in your calendar app.", error: true)
                }
                small("Option 1: one calendar with everything (simplest).")
                ProfileFeedRow(f: first, actions: actions)
                small("Option 2: separate calendars instead, each with its own color. Not together with option 1, or everything shows up twice.")
                ForEach(Array(feeds.dropFirst()), id: \.key) { f in ProfileFeedRow(f: f, actions: actions) }
                Muted("Keep the links private: anyone who has one can see what's in it. Google Calendar adds a calendar from a link on a computer (Other calendars → From URL); then it shows in the phone app too.", size: 12)
                HStack(spacing: 4) {
                    LinkButton("Make new links") { renew = true }
                    LinkButton("Turn off", danger: true) { off = true }
                }
            } else {
                Muted("Your MHS Today calendar in Google, iPhone or any calendar app.", size: 13)
                SmallButton("Get my calendar links", enabled: !actions.busy) {
                    actions.run(then: reload) { try await Site.send("POST", "/api/me/calendar", JSON()) }
                }
            }
        }
        .alert("Make new links? The old ones stop working, so calendars using them stop updating.", isPresented: $renew) {
            Button("Make new links", role: .destructive) { actions.run("New links made", then: reload) { try await Site.send("POST", "/api/me/calendar", JSON()) } }
            Button("Cancel", role: .cancel) {}
        }
        .alert("Turn off your calendar links? Calendars that use them stop updating. You can get new links any time.", isPresented: $off) {
            Button("Turn off", role: .destructive) { actions.run("Calendar links turned off", then: reload) { try await Site.send("DELETE", "/api/me/calendar") } }
            Button("Cancel", role: .cancel) {}
        }
    }

    private func small(_ t: String) -> some View { Text(t).font(.system(size: 14)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true) }
}

private struct ProfileFeedRow: View {
    let f: ProfileFeed
    @ObservedObject var actions: Actions
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Strong(f.name, size: 15)
            Muted(f.contains, size: 12)
            FlowRow {
                SecondaryButton("Copy link") { UIPasteboard.general.string = f.url; actions.say("Link copied") }
                // webcal: goes to the Calendar app (it subscribes to the link), not to Safari
                SecondaryButton("Open in a calendar app") { open() }
            }
        }
        .padding(.vertical, 4)
    }

    private func open() {
        let a = actions
        guard let url = URL(string: f.url.replacing(/^https?:/, with: "webcal:")) else { return }
        UIApplication.shared.open(url, options: [:]) { ok in
            if !ok { Task { @MainActor in a.say("No calendar app here can subscribe to a link. Copy it instead.") } }
        }
    }
}

private struct ProfileSchoolCalsCard: View {
    let cals: [ProfileSchoolCal]
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    var body: some View {
        SiteCard(title: "School calendars") {
            Muted("What the school's own calendars have shows on Today and Calendar. Turn off the ones you don't want.", size: 13)
            ForEach(cals, id: \.id) { cal in
                CheckRow(label: "\(cal.label) · \(cal.name)" + (cal.updated ? " · \(cal.events) coming up" : " · not loaded yet"),
                         on: Binding(get: { cal.on }, set: { on in toggle(cal, on) }))
            }
        }
    }

    private func toggle(_ cal: ProfileSchoolCal, _ on: Bool) {
        let offIds = cals.filter { $0.id == cal.id ? !on : !$0.on }.map(\.id)
        actions.run("\(cal.label) calendar \(on ? "on" : "off")", then: reload) {
            try await Site.send("PUT", "/api/me/school-calendars", ["off": offIds])
        }
    }
}

// MARK: Account

private struct ProfileAccountCard: View {
    @Environment(\.site) private var c
    @EnvironmentObject private var model: AppModel
    let u: ProfileUser
    @ObservedObject var actions: Actions
    let go: (RootView.Screen) -> Void
    @State private var confirm = ""

    var body: some View {
        SiteCard(title: "Account") {
            SecondaryButton("Sign in, sign out, update now") { go(.account) }
            Text("Delete my account").font(.system(size: 15, weight: .bold)).foregroundStyle(c.danger).padding(.top, 8)
            Muted(u.teacher ? "Removes your classes, your lesson plans and your events for good. You can always sign in again to start over."
                  : "Removes your profile, classes, friends and everything you added, for good. You can always sign in again to start over.", size: 13)
            Field(label: "Type DELETE to confirm", text: limited($confirm, 10))
            SmallButton("Delete my account", enabled: confirm.trimmingCharacters(in: .whitespaces).uppercased() == "DELETE" && !actions.busy) {
                let m = model
                actions.run("Account deleted") {
                    try await Site.send("DELETE", "/api/me")
                    if !Demo.on { await m.signOut() } // the session is gone with the account
                }
            }
        }
    }
}
