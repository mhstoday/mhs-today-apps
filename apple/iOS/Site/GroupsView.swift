import SwiftUI
import MhsCore

// Groups (groups.js and group.js), as the Android app's GroupsScreen.kt: the directory of clubs, sports and
// student groups, starting one, and (inside this page, with a way back) one group's own page. Built into the app.

struct GroupsView: View {
    let go: (RootView.Screen) -> Void
    /// The group open on this page; nil: the directory.
    @State private var open: String? = GroupsView.debugGroup

    var body: some View {
        if let id = open {
            GroupsDetailView(id: id, go: go, back: { open = nil }).id(id)
        } else {
            GroupsDirectory(go: go, openGroup: { open = $0 })
        }
    }

    /// Debug builds started with `-group g1` open that group (for simulator screenshots).
    private static var debugGroup: String? {
        #if DEBUG
        return UserDefaults.standard.string(forKey: "group")
        #else
        return nil
        #endif
    }
}

private struct GroupsList {
    let me: FriendsMe
    let groups: [GroupsCard]
}

private struct GroupsDirectory: View {
    @Environment(\.site) private var c
    let go: (RootView.Screen) -> Void
    let openGroup: (String) -> Void
    @StateObject private var loader = Loader<GroupsList> { f in
        let u = try await FriendsMe.load(f)
        let list = try await f.arr("/api/groups")
        // invitations (and, for admins, groups waiting for approval) first, then mine, then the rest
        func rank(_ g: GroupsCard) -> Int { g.myRole == "invited" || (u.admin && !g.approved) ? 0 : g.member ? 1 : 2 }
        let groups = list.map(GroupsCard.init).sorted {
            rank($0) != rank($1) ? rank($0) < rank($1) : $0.name.lowercased() < $1.name.lowercased()
        }
        return GroupsList(me: u, groups: groups)
    }
    @StateObject private var actions = Actions()
    @State private var q = ""
    @State private var kind = ""
    @State private var mine = false

    var body: some View {
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
            PageTitle(text: "Groups", sub: "Clubs, sports and student groups")
            SiteCard {
                Field(label: "", text: friendsLimited($q, 60), placeholder: "Search groups").autocorrectionDisabled()
                FlowRow(spacing: 6) {
                    GroupsChip(text: "All", on: kind.isEmpty) { kind = "" }
                    ForEach(groupsKinds, id: \.key) { k in GroupsChip(text: k.label, on: kind == k.key) { kind = kind == k.key ? "" : k.key } }
                    GroupsChip(text: "Mine", on: mine) { mine.toggle() }
                }.padding(.top, 4)
            }
            let shown = filtered(d.groups)
            if shown.isEmpty {
                SiteCard {
                    Muted(!d.groups.isEmpty ? "No groups match."
                          : d.me.teacher ? "No groups yet. When a club's student leaders invite you to be its advisor, the invitation shows up here."
                          : "No groups yet. Start one below!")
                }
            }
            ForEach(shown) { g in card(g, d.me) }
            if !d.me.teacher { CreateGroupCard(actions: actions, opened: openGroup) }
        }
    }

    private func filtered(_ groups: [GroupsCard]) -> [GroupsCard] {
        let needle = q.trimmingCharacters(in: .whitespaces).lowercased()
        return groups.filter { g in
            (kind.isEmpty || g.kind == kind) && (!mine || g.member) && (needle.isEmpty || "\(g.name) \(g.description)".lowercased().contains(needle))
        }
    }

    private func card(_ g: GroupsCard, _ me: FriendsMe) -> some View {
        SiteCard {
            Text(g.name).font(.system(size: 18, weight: .bold)).foregroundStyle(c.link)
            HStack(spacing: 6) {
                Muted(g.sub, size: 13)
                if !g.approved { Badge(text: "Waiting for approval", bg: c.border, fg: c.text) }
            }
            if g.myRole == "invited" { small("Its leaders asked you to be the advisor.") }
            if !g.description.isEmpty { small(g.description.count > 160 ? g.description.prefix(157) + "…" : g.description) }
            FlowRow {
                GroupsJoinControls(g: g, me: me, actions: actions, reload: reload)
                if me.admin && !g.approved {
                    SecondaryButton("Approve", enabled: !actions.busy) {
                        actions.run("\(g.name) approved", then: reload) { try await Site.send("PUT", "/api/admin/groups/\(g.id)", ["approved": true]) }
                    }
                }
                LinkButton("Open →") { openGroup(g.id) }
            }.padding(.top, 2)
        }
        .contentShape(Rectangle())
        .onTapGesture { openGroup(g.id) }
    }

    private func small(_ s: String) -> some View {
        Text(s).font(.system(size: 14)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true)
    }

    private func reload() async { await loader.reload() }
}

/// A filter chip (All, Club, Sport, Student group, Mine).
private struct GroupsChip: View {
    @Environment(\.site) private var c
    let text: String, on: Bool, action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 4) {
                if on { Image(systemName: "checkmark").font(.system(size: 11, weight: .bold)) }
                Text(text).font(.system(size: 14, weight: .medium))
            }
            .foregroundStyle(on ? c.text : c.muted)
            .padding(.horizontal, 12).frame(height: 32)
            .background(on ? c.primary.opacity(c.dark ? 0.3 : 0.14) : .clear, in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(on ? .clear : c.border, lineWidth: 1))
            .contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}

/// Leader / Member badge, or Join / Ask to join, or the advisor invitation's buttons.
struct GroupsJoinControls: View {
    @Environment(\.site) private var c
    let g: GroupsCard
    let me: FriendsMe
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    var onDecline: (() async -> Void)?

    var body: some View {
        switch g.myRole {
        case "leader": Badge(text: "Leader", bg: c.gold, fg: c.onGold)
        case "advisor": Badge(text: "Advisor", bg: c.gold, fg: c.onGold)
        case "member": Badge(text: "Member", bg: c.gold, fg: c.onGold)
        case "requested": Muted("Request sent. Waiting for a leader", size: 13)
        case "invited":
            SmallButton("Be the advisor", enabled: !actions.busy) {
                actions.run("You're the advisor of \(g.name)", then: reload) { try await Site.send("POST", "/api/groups/\(g.id)/advisor-invites/accept", [:]) }
            }
            SecondaryButton("Decline", enabled: !actions.busy) {
                let me = me.id ?? ""
                actions.run("Invitation declined", then: onDecline ?? reload) { try await Site.send("DELETE", "/api/groups/\(g.id)/advisor-invites/\(me)") }
            }
        default:
            if g.approved && !me.teacher {
                SmallButton(g.joinPolicy == "open" ? "Join" : "Ask to join", enabled: !actions.busy) {
                    let a = actions, name = g.name, id = g.id
                    a.run(then: reload) {
                        let r = try await Site.send("POST", "/api/groups/\(id)/join", [:]) as? JSON
                        if Demo.on { return }
                        a.say(r?.string("myRole") == "member" ? "You joined \(name)" : "Request sent to \(name)'s leaders")
                    }
                }
            }
        }
    }
}

/// What a change answered, for `then` to use (the new group's id).
@MainActor
final class GroupsAnswer { var id: String? }

private struct CreateGroupCard: View {
    @Environment(\.site) private var c
    @ObservedObject var actions: Actions
    let opened: (String) -> Void
    @State private var open = false
    @State private var name = ""
    @State private var kind = "club"
    @State private var description = ""
    @State private var join = "open"

    var body: some View {
        SiteCard(title: "Start a group", asideLabel: open ? nil : "Start one", aside: { open = true }) {
            if !open {
                Muted("An admin approves new groups before they're listed for everyone.", size: 13)
            } else {
                Field(label: "Name", text: friendsLimited($name, 60))
                Choice(label: "Kind", options: groupsKinds, value: $kind)
                Field(label: "What it's about", text: friendsLimited($description, 600), lines: 3)
                Choice(label: "Who can join", options: groupsJoinPolicies, value: $join)
                Muted("You'll be its leader. An admin approves it before it's listed for everyone.", size: 13)
                FlowRow {
                    SmallButton("Start the group", enabled: !name.trimmingCharacters(in: .whitespaces).isEmpty && !actions.busy) { start() }
                    SecondaryButton("Cancel") { open = false }
                }.padding(.top, 2)
            }
        }
    }

    private func start() {
        let body: JSON = ["name": name, "kind": kind, "description": description, "joinPolicy": join]
        let answer = GroupsAnswer()
        actions.run("Group created", then: { if let id = answer.id { opened(id) } }) {
            let r = try await Site.send("POST", "/api/groups", body) as? JSON
            answer.id = r?.str("id")
        }
    }
}
