import SwiftUI
import UIKit
import MhsCore

// Friends (friends.js), as the Android app's FriendsScreen.kt: your code, add by code or name, requests,
// where friends are, what each can see. All built into the app: nothing here opens mhstoday.com.

/// A friend, as /api/friends sends them.
private struct Friend: Identifiable {
    let id: String, name: String
    let classes: [String: SchoolClass]? // nil: they don't share their schedule with you
    let lunches: [Character: String]?   // friends who share only their lunch
    let avatar: FriendsAvatar
    let pronouns: String
    let grade: Int?
    let bio: String
    let interests: [String]
    let myLevel: String // what you share with them

    init(_ o: JSON) {
        id = o.string("id"); name = o.string("name")
        classes = o.obj("classes").map { Bell.classes(from: $0) }
        lunches = o.obj("lunches").map { l in
            var out: [Character: String] = [:]
            for (k, v) in l where k.count == 1 { if let s = v as? String { out[k.first!] = s } }
            return out
        }
        avatar = FriendsAvatar(o.obj("avatar"))
        pronouns = o.string("pronouns")
        grade = FriendsPerson.grade(o)
        bio = o.string("bio")
        interests = o.strings("interests")
        myLevel = o.str("myLevel") ?? "full"
    }

    func lunchOn(_ letter: Character?) -> String? {
        guard let letter else { return nil }
        if let lunches { return lunches[letter] }
        return classes.flatMap { Bell.lunchFor($0, letter) }
    }

    var sub: String { [pronouns.isEmpty ? nil : pronouns, grade.map { "\($0)th grade" }].compactMap { $0 }.joined(separator: " · ") }

    /// What they're doing now (friendNowText in app.js): the text, and whether it is muted.
    func now(_ cal: SchoolCalendar, _ bell: Bell, _ now: SchoolNow) -> (String, Bool) {
        if classes == nil && lunches == nil { return ("Schedule hidden", true) }
        let day = cal.dayInfo(now.date)
        if !day.schoolDay { return ("No school today", true) }
        switch bell.currentPeriod(day.scheduleType, minutes: now.minutes) {
        case .beforeSchool: return ("School hasn't started", true)
        case .afterSchool: return ("School's out", true)
        case .passing: return ("Passing period", true)
        case .inClass(let p, _, _):
            let classPeriod = p.hour != nil || p.advisory || (p.block.map { Bell.blockKeys.contains($0) } ?? false)
            if !classPeriod { return (p.label, false) }
            if bell.isLunchPeriod(day.scheduleType, p) {
                let lunch = lunchOn(day.dayLetter)
                if let lunch, bell.atLunch(day.scheduleType, lunch, minutes: now.minutes) != nil { return ("At \(lunch) Lunch", false) }
            }
            guard let classes else { return ("Shares lunch only", true) }
            let c = Bell.classFor(classes, day.dayLetter, p)
            if Bell.outOfSchool(c) { return ("Out of school", true) }
            guard let c else { return p.advisory ? ("Advisory", false) : ("No class set", true) }
            return (c.name + (c.room.isEmpty ? "" : " · Rm \(c.room)"), false)
        }
    }
}

private struct FriendsData {
    let me: FriendsMe
    let classes: [String: SchoolClass]
    let friends: [Friend]
    let incoming: [FriendsPerson], outgoing: [FriendsPerson], suggestions: [FriendsPerson]
}

private let levels: [(key: String, label: String)] = [("full", "Classes + lunch"), ("lunch", "Lunch only"), ("none", "Nothing")]
private func pretty(_ code: String) -> String { code.count > 5 ? "\(code.prefix(5))-\(code.dropFirst(5))" : code }

struct FriendsView: View {
    let go: (RootView.Screen) -> Void
    @EnvironmentObject private var model: AppModel
    @StateObject private var loader = Loader<FriendsData> { f in
        let me = try await FriendsMe.load(f)
        let r = try await f.obj("/api/friends")
        let cl = try await f.obj("/api/classes")
        let sug = try await f.maybe { try await f.obj("/api/friends/suggestions").objs("suggestions").map(FriendsPerson.init) }
        return FriendsData(
            me: me, classes: Bell.classes(from: cl), friends: r.objs("friends").map(Friend.init),
            incoming: r.objs("incoming").map(FriendsPerson.init), outgoing: r.objs("outgoing").map(FriendsPerson.init),
            suggestions: sug ?? [])
    }
    @StateObject private var actions = Actions()

    var body: some View {
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
            PageTitle(text: "Friends")
            if !d.incoming.isEmpty || !d.outgoing.isEmpty { requests(d) }
            // where friends are changes through the day: a fresh "now" every 30 seconds, as the site does
            TimelineView(.periodic(from: .now, by: 30)) { ctx in myFriends(d, ctx.date) }
            AddFriendCard(code: d.me.friendCode, actions: actions, reload: reload)
            if !d.suggestions.isEmpty { suggestions(d) }
        }
    }

    private func reload() async { await loader.reload() }

    private func requests(_ d: FriendsData) -> some View {
        SiteCard(title: "Requests") {
            ForEach(d.incoming) { r in
                FriendsPersonRow(p: r, sub: "wants to be friends") {
                    SmallButton("Accept", enabled: !actions.busy) {
                        actions.run("You and \(r.name) are friends", then: reload) { try await Site.send("POST", "/api/friends/\(r.id)/accept", [:]) }
                    }
                    SecondaryButton("Decline", enabled: !actions.busy) {
                        actions.run("Request declined", then: reload) { try await Site.send("DELETE", "/api/friends/\(r.id)") }
                    }
                }
            }
            ForEach(d.outgoing) { r in
                FriendsPersonRow(p: r, sub: "Request sent. Waiting for them to accept") {
                    LinkButton("Cancel", danger: true) {
                        actions.run("Request cancelled", then: reload) { try await Site.send("DELETE", "/api/friends/\(r.id)") }
                    }
                }
            }
        }
    }

    private func myFriends(_ d: FriendsData, _ t: Date) -> some View {
        let cal = model.snap.calendar
        let now = cal.map { SimpleMode.schoolNow(tz: $0.tz, offsetMs: model.snap.offsetMs, now: t) }
        let bell = cal.map { Bell(calendar: $0) }
        return SiteCard(title: "My friends") {
            if d.friends.isEmpty { Muted("No friends yet. Search for someone's name, or share your code.") }
            ForEach(Array(d.friends.enumerated()), id: \.element.id) { i, f in
                if i > 0 { Divider1() }
                FriendCard(f: f, mine: d.classes, cal: cal, bell: bell, now: now, actions: actions, reload: reload)
            }
        }
    }

    private func suggestions(_ d: FriendsData) -> some View {
        SiteCard(title: "People you may know") {
            ForEach(d.suggestions) { s in
                let sub = [
                    s.mutual > 0 ? "\(s.mutual) mutual friend\(s.mutual == 1 ? "" : "s")" : nil,
                    s.sharedClasses > 0 ? (s.sharedClasses == 1 ? "In one of your classes" : "In \(s.sharedClasses) of your classes") : nil,
                ].compactMap { $0 }.joined(separator: " · ")
                FriendsPersonRow(p: s, sub: sub) {
                    SmallButton("Add friend", enabled: !actions.busy) {
                        actions.run("Request sent to \(s.name)", then: reload) { try await Site.send("POST", "/api/friends/request", ["id": s.id]) }
                    }
                    LinkButton("Hide") {
                        actions.run(then: reload) { try await Site.send("POST", "/api/friends/suggestions/\(s.id)/hide", [:]) }
                    }
                }
            }
        }
    }
}

/// A person with their avatar, name and grade, a line under it, and buttons on the right.
struct FriendsPersonRow<Buttons: View>: View {
    let p: FriendsPerson
    let sub: String?
    @ViewBuilder var buttons: Buttons
    var body: some View {
        HStack(spacing: 10) {
            FriendsAvatarView(name: p.name, avatar: p.avatar, size: 36)
            VStack(alignment: .leading, spacing: 1) {
                Strong(p.name + (p.grade.map { " · \($0)th grade" } ?? ""), size: 15)
                if let sub, !sub.isEmpty { Muted(sub, size: 13) }
            }
            Spacer(minLength: 4)
            HStack(spacing: 4) { buttons }.fixedSize()
        }.padding(.vertical, 4)
    }
}

private struct FriendCard: View {
    @Environment(\.site) private var c
    let f: Friend
    let mine: [String: SchoolClass]
    let cal: SchoolCalendar?, bell: Bell?, now: SchoolNow?
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var profile = false
    @State private var remove = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button { profile = true } label: {
                HStack(spacing: 10) {
                    FriendsAvatarView(name: f.name, avatar: f.avatar, size: 44)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(f.name).font(.system(size: 16, weight: .bold)).foregroundStyle(c.link)
                        if !f.sub.isEmpty { Muted(f.sub, size: 13) }
                    }
                    Spacer(minLength: 0)
                }.contentShape(Rectangle())
            }.buttonStyle(.plain)
            if let cal, let bell, let now {
                let (text, muted) = f.now(cal, bell, now)
                Text(text).font(.system(size: 14)).foregroundStyle(muted ? c.muted : c.text)
                let day = cal.dayInfo(now.date)
                if day.schoolDay, let letter = day.dayLetter, let theirs = f.lunchOn(letter) {
                    let same = Bell.lunchFor(mine, letter) == theirs
                    Text("Today: " + (same ? "Same lunch as you (\(theirs))" : "\(theirs) Lunch"))
                        .font(.system(size: 14)).foregroundStyle(same ? c.ok : c.muted)
                }
            }
            HStack(alignment: .bottom, spacing: 6) {
                Choice(label: "They see", options: levels, value: Binding(get: { f.myLevel }, set: { v in
                    guard v != f.myLevel else { return }
                    let label = levels.first { $0.key == v }?.label.lowercased() ?? v
                    actions.run("\(f.name) can now see: \(label)", then: reload) { try await Site.send("PUT", "/api/friends/\(f.id)", ["level": v]) }
                }))
                ReportLink(kind: "profile", id: f.id, what: "\(f.name)'s profile", actions: actions)
                LinkButton("Remove", danger: true) { remove = true }
            }
        }
        .padding(.vertical, 6)
        .friendsConfirm("Remove \(f.name) from your friends?", yes: "Remove", shown: $remove) {
            actions.run("\(f.name) removed", then: reload) { try await Site.send("DELETE", "/api/friends/\(f.id)") }
        }
        .sheet(isPresented: $profile) { profileSheet.environment(\.site, c) }
    }

    private var profileSheet: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                FriendsAvatarView(name: f.name, avatar: f.avatar, size: 56)
                VStack(alignment: .leading, spacing: 2) {
                    Text(f.name).font(.system(size: 22, weight: .bold)).foregroundStyle(c.text)
                    if !f.sub.isEmpty { Muted(f.sub) }
                }
            }
            if !f.bio.isEmpty { Text(f.bio).font(.system(size: 15)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true) }
            if !f.interests.isEmpty {
                FlowRow(spacing: 4) { ForEach(f.interests, id: \.self) { Badge(text: $0, bg: c.border, fg: c.text) } }
            }
            if f.bio.isEmpty && f.interests.isEmpty { Muted("They haven't filled in their profile yet.") }
            HStack { Spacer(); LinkButton("Close") { profile = false } }
            Spacer(minLength: 0)
        }
        .padding(24)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(c.card.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }
}

private struct AddFriendCard: View {
    @Environment(\.site) private var c
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var myCode: String
    @State private var friendCode = ""
    @State private var found: String?
    @State private var codeError: String?
    @State private var query = ""
    @State private var results: (list: [FriendsPerson], more: Bool)?
    @State private var searchError: String?
    @State private var newCode = false

    init(code: String?, actions: Actions, reload: @escaping () async -> Void) {
        _myCode = State(initialValue: code ?? "")
        self.actions = actions
        self.reload = reload
    }

    var body: some View {
        SiteCard(title: "Add a friend") {
            if !myCode.isEmpty {
                Text("Your friend code").font(.system(size: 14)).foregroundStyle(c.text)
                Strong(pretty(myCode), size: 22)
                FlowRow {
                    SecondaryButton("Copy code") { UIPasteboard.general.string = pretty(myCode); actions.say("Copied") }
                    if let url = URL(string: Api.base + "/friends.html?code=\(enc(myCode))") {
                        ShareLink(item: url) {
                            Text("Share invite link").font(.system(size: 14, weight: .medium)).foregroundStyle(c.text)
                                .padding(.horizontal, 14).frame(height: 34)
                                .overlay(Capsule().stroke(c.muted, lineWidth: 1)).contentShape(Capsule())
                        }.buttonStyle(.plain)
                    }
                    LinkButton("Get a new code") { newCode = true }
                }
                Divider1().padding(.vertical, 4)
            }
            Text("Add by their code").font(.system(size: 14)).foregroundStyle(c.text)
            HStack(spacing: 6) {
                Field(label: "", text: Binding(get: { friendCode }, set: { friendCode = String($0.prefix(20)); found = nil; codeError = nil }),
                      placeholder: "Friend code")
                    .textInputAutocapitalization(.characters).autocorrectionDisabled()
                SmallButton("Find", enabled: !friendCode.trimmingCharacters(in: .whitespaces).isEmpty) { lookUp() }.fixedSize()
            }
            if let codeError { Notice(codeError, error: true) }
            if let found {
                Notice("Send a friend request to \(found)?") {
                    LinkButton("Send") { sendRequest(found) }
                    LinkButton("Cancel") { self.found = nil }
                }
            }
            Divider1().padding(.vertical, 4)
            Text("Or search by name").font(.system(size: 14)).foregroundStyle(c.text)
            HStack(spacing: 6) {
                Field(label: "", text: friendsLimited($query, 60), placeholder: "Name").autocorrectionDisabled()
                SmallButton("Search", enabled: query.trimmingCharacters(in: .whitespaces).count >= 2) { search() }.fixedSize()
            }
            if let searchError { Notice(searchError, error: true) }
            if let results {
                if results.list.isEmpty { Muted("No one found. They may have turned off name search, so ask for their friend code.", size: 13) }
                ForEach(results.list) { p in
                    FriendsPersonRow(p: p, sub: nil) {
                        switch p.status ?? "none" {
                        case "friends": Muted("Friends", size: 13)
                        case "requested": Muted("Request sent", size: 13)
                        case "incoming":
                            SmallButton("Accept", enabled: !actions.busy) {
                                actions.run("You and \(p.name) are friends", then: { await reload(); search() }) {
                                    try await Site.send("POST", "/api/friends/\(p.id)/accept", [:])
                                }
                            }
                        default:
                            SecondaryButton("Add friend", enabled: !actions.busy) {
                                actions.run("Request sent to \(p.name)", then: { await reload(); search() }) {
                                    try await Site.send("POST", "/api/friends/request", ["id": p.id])
                                }
                            }
                        }
                    }
                }
                if results.more { Muted("More people match. Add a last name to narrow it down.", size: 13) }
            }
        }
        .friendsConfirm("Get a new code? Your old code and invite links will stop working. Current friends are not affected.",
                        yes: "New code", shown: $newCode) {
            actions.run("New code ready") {
                let r = try await Site.send("POST", "/api/me/friend-code", [:]) as? JSON
                if let code = r?.str("friendCode") { myCode = code }
            }
        }
    }

    private func lookUp() {
        let code = friendCode
        Task {
            do {
                let r = try await Site.send("POST", "/api/friends/lookup", ["code": code]) as? JSON
                found = r?.string("name") ?? ""
                codeError = nil
            } catch {
                codeError = error.localizedDescription
                found = nil
            }
        }
    }

    private func sendRequest(_ name: String) {
        let code = friendCode
        let a = actions
        a.run(then: { friendCode = ""; found = nil; await reload() }) {
            let r = try await Site.send("POST", "/api/friends/request", ["code": code]) as? JSON
            if Demo.on { return }
            a.say(r?.string("status") == "friends" ? "You and \(r?.string("name") ?? name) are now friends" : "Request sent to \(r?.str("name") ?? name)")
        }
    }

    private func search() {
        let q = query
        Task {
            do {
                let r = try await Site.send("POST", "/api/friends/search", ["q": q]) as? JSON
                results = (r?.objs("results").map(FriendsPerson.init) ?? [], r?.bool("more") ?? false)
                searchError = nil
            } catch {
                searchError = error.localizedDescription
            }
        }
    }
}
