import SwiftUI
import MhsCore

// One group (group.js), as the Android app's GroupScreen: its head (links, join / leave), requests to join,
// the board and polls, events, members, the staff advisor and editing it. Its links open inside the app.

private struct GroupData {
    let me: FriendsMe
    let g: GroupsDetail?
    let missing: String?
    let board: GroupsBoard?
    let boardError: String?
    let events: [GroupsEvent]?
}

struct GroupsDetailView: View {
    @EnvironmentObject private var model: AppModel
    let go: (RootView.Screen) -> Void
    let back: () -> Void
    @StateObject private var loader: Loader<GroupData>
    @StateObject private var actions = Actions()

    init(id: String, go: @escaping (RootView.Screen) -> Void, back: @escaping () -> Void) {
        self.go = go
        self.back = back
        _loader = StateObject(wrappedValue: Loader<GroupData> { f in
            let me = try await FriendsMe.load(f)
            let g: GroupsDetail
            do {
                g = GroupsDetail(try await f.obj("/api/groups/\(enc(id))"))
            } catch SiteError.notSignedIn {
                throw SiteError.notSignedIn
            } catch {
                let notFound = (error as? Api.HttpError)?.status == 404
                return GroupData(me: me, g: nil, missing: notFound ? "That group doesn't exist, or it hasn't been approved yet." : error.localizedDescription,
                                 board: nil, boardError: nil, events: nil)
            }
            let gid = g.card.id
            let events = try await f.maybe { try await f.arr("/api/events?group=\(enc(gid))").map(GroupsEvent.init) }
            var board: GroupsBoard?, boardError: String?
            if g.card.member || me.admin {
                do { board = GroupsBoard(try await f.obj("/api/groups/\(enc(gid))/board")) }
                catch SiteError.notSignedIn { throw SiteError.notSignedIn }
                catch { boardError = error.localizedDescription }
            }
            return GroupData(me: me, g: g, missing: nil, board: board, boardError: boardError, events: events)
        })
    }

    var body: some View {
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
            HStack { LinkButton("← All groups", action: back); Spacer() }.frame(maxWidth: 720)
            if let g = d.g {
                let c = g.card
                GroupHead(me: d.me, g: g, actions: actions, reload: reload, back: back)
                if let requests = g.requests, !requests.isEmpty {
                    SiteCard(title: "Requests to join") {
                        ForEach(requests) { p in
                            GroupsMemberRow(p: p, role: nil) {
                                SmallButton("Accept", enabled: !actions.busy) { groupsSetRole(actions, c, p, "member", "\(p.name) joined", reload) }
                                SecondaryButton("Decline", enabled: !actions.busy) { groupsSetRole(actions, c, p, nil, "Request declined", reload) }
                            }
                        }
                    }
                }
                if d.board != nil || d.boardError != nil {
                    GroupsBoardCard(g: c, canManage: g.canManage, board: d.board, error: d.boardError, actions: actions, reload: reload)
                    if let b = d.board, !b.polls.isEmpty || g.canManage {
                        GroupsPollsCard(g: c, canManage: g.canManage, polls: b.polls, actions: actions, reload: reload)
                    }
                }
                eventsCard(d, g)
                if g.members != nil { GroupsMembersCard(me: d.me, g: g, actions: actions, reload: reload) }
                if g.canManage {
                    GroupsAdvisorCard(g: c, invites: g.advisorInvites ?? [], actions: actions, reload: reload)
                    GroupsEditCard(g: g, actions: actions, reload: reload, back: back)
                }
            } else {
                PageTitle(text: "Group")
                Notice(d.missing ?? "That group didn't load.", error: true)
            }
        }
    }

    private func reload() async { await loader.reload() }

    private var today: String {
        if let cal = model.snap.calendar { return SimpleMode.schoolNow(tz: cal.tz, offsetMs: model.snap.offsetMs).date.description }
        return DateField.format.string(from: Date())
    }

    private func eventsCard(_ d: GroupData, _ g: GroupsDetail) -> some View {
        let today = today
        let upcoming = d.events?.filter { $0.end >= today }
        return SiteCard(title: "Events", asideLabel: g.canManage ? "Add an event" : nil, aside: { go(.events) }) {
            if let upcoming {
                if upcoming.isEmpty { Muted("No upcoming events.") }
                ForEach(Array(upcoming.enumerated()), id: \.element.id) { i, e in
                    if i > 0 { Divider1() }
                    GroupsEventRow(e: e, today: today, actions: actions, reload: reload, go: go)
                }
            } else {
                Muted("The events didn't load.")
            }
            if g.canManage { Muted("On the Events page, pick this group under \"Post as\" to add one for it.", size: 13) }
        }
    }
}

/// A member's (or a request's) role change; role nil takes them out.
@MainActor
func groupsSetRole(_ actions: Actions, _ g: GroupsCard, _ p: FriendsPerson, _ role: String?, _ message: String, _ reload: @escaping () async -> Void) {
    let body: JSON = ["role": role.map { $0 as Any } ?? NSNull()]
    actions.run(message, then: reload) { try await Site.send("PUT", "/api/groups/\(g.id)/members/\(p.id)", body) }
}

private struct GroupHead: View {
    @Environment(\.site) private var c
    @EnvironmentObject private var model: AppModel
    let me: FriendsMe
    let g: GroupsDetail
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    let back: () -> Void
    @State private var leave = false

    var body: some View {
        let card = g.card
        SiteCard {
            Text(card.name).font(.system(size: 24, weight: .bold)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true)
            FlowRow(spacing: 6, lineSpacing: 4) {
                Muted(card.sub, size: 14)
                if card.myRole == "leader" { Badge(text: "You lead this group", bg: c.gold, fg: c.onGold) }
                if card.myRole == "advisor" { Badge(text: "You're the advisor", bg: c.gold, fg: c.onGold) }
                if !card.approved { Badge(text: "Waiting for an admin to approve it", bg: c.border, fg: c.text) }
            }
            if !card.description.isEmpty { small(card.description) }
            if !card.advisor.isEmpty { small("Advisor: \(card.advisor)") }
            ForEach(g.links, id: \.self) { l in
                LinkButton(l.title) {
                    // a group's own links (third-party pages) open in the app's page viewer, never Safari
                    if let u = URL(string: l.url), ["http", "https"].contains(u.scheme?.lowercased() ?? "") { model.webPage = WebPage(url: u) }
                    else { actions.say("That link can't be opened") }
                }
            }
            FlowRow {
                if card.member { SecondaryButton("Leave group", enabled: !actions.busy) { leave = true } }
                else { GroupsJoinControls(g: card, me: me, actions: actions, reload: reload, onDecline: { back() }) }
                if me.admin && !card.approved {
                    SmallButton("Approve group", enabled: !actions.busy) {
                        actions.run("Group approved", then: reload) { try await Site.send("PUT", "/api/admin/groups/\(card.id)", ["approved": true]) }
                    }
                }
                if me.admin && card.approved {
                    LinkButton("Unlist") {
                        actions.run("Group unlisted", then: reload) { try await Site.send("PUT", "/api/admin/groups/\(card.id)", ["approved": false]) }
                    }
                }
            }.padding(.top, 2)
        }
        .friendsConfirm("Leave \(card.name)?", yes: "Leave", shown: $leave) {
            actions.run("You left \(card.name)", then: reload) { try await Site.send("POST", "/api/groups/\(card.id)/leave", [:]) }
        }
    }

    private func small(_ s: String) -> some View {
        Text(s).font(.system(size: 14)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true)
    }
}

/// A member with their avatar and role, and buttons on the right.
struct GroupsMemberRow<Buttons: View>: View {
    let p: FriendsPerson
    let role: String?
    @ViewBuilder var buttons: Buttons
    var body: some View {
        HStack(spacing: 10) {
            FriendsAvatarView(name: p.name, avatar: p.avatar, size: 32)
            VStack(alignment: .leading, spacing: 1) {
                Strong(p.name, size: 15)
                if let role, role != "member" { Muted(role, size: 13) }
            }
            Spacer(minLength: 4)
            HStack(spacing: 4) { buttons }.fixedSize()
        }.padding(.vertical, 4)
    }
}

extension GroupsMemberRow where Buttons == EmptyView {
    init(p: FriendsPerson, role: String?) { self.init(p: p, role: role) { EmptyView() } }
}

private struct GroupsMembersCard: View {
    let me: FriendsMe
    let g: GroupsDetail
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var remove: FriendsPerson?

    var body: some View {
        let c = g.card
        SiteCard(title: "Members") {
            ForEach(g.members ?? []) { m in
                let p = m.person
                GroupsMemberRow(p: p, role: m.role)
                if g.canManage && p.id != me.id {
                    FlowRow(spacing: 0) {
                        if m.role != "advisor" {
                            LinkButton(m.role == "leader" ? "Remove leader" : "Make leader") {
                                if actions.busy { return }
                                if m.role == "leader" { groupsSetRole(actions, c, p, "member", "\(p.name) is no longer a leader", reload) }
                                else { groupsSetRole(actions, c, p, "leader", "\(p.name) is now a leader", reload) }
                            }
                        }
                        if me.admin {
                            LinkButton(m.role == "advisor" ? "Remove advisor" : "Make advisor") {
                                if actions.busy { return }
                                if m.role == "advisor" { groupsSetRole(actions, c, p, "member", "\(p.name) is no longer the advisor", reload) }
                                else { groupsSetRole(actions, c, p, "advisor", "\(p.name) is now an advisor", reload) }
                            }
                        }
                        // (an advisor is changed or removed by an admin only)
                        if m.role != "advisor" || me.admin {
                            LinkButton("Remove", danger: true) { if !actions.busy { remove = p } }
                        }
                    }.padding(.leading, 36)
                }
            }
        }
        .alert("Remove \(remove?.name ?? "them") from the group?",
               isPresented: Binding(get: { remove != nil }, set: { if !$0 { remove = nil } })) {
            Button("Remove", role: .destructive) {
                if let p = remove { groupsSetRole(actions, c, p, nil, "\(p.name) removed", reload) }
            }
            Button("Cancel", role: .cancel) {}
        }
    }
}

// MARK: leaders: the advisor, editing the group

private struct GroupsAdvisorCard: View {
    @Environment(\.site) private var c
    let g: GroupsCard
    let invites: [FriendsPerson]
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var q = ""
    @State private var found: [FriendsPerson]?

    var body: some View {
        SiteCard(title: "Staff advisor") {
            Muted("Invite a teacher who uses MHS Today to be the advisor. They can do everything a leader can.", size: 13)
            if !invites.isEmpty {
                Strong("Waiting for an answer", size: 15)
                ForEach(invites) { p in
                    GroupsMemberRow(p: p, role: nil) {
                        LinkButton("Take back", danger: true) {
                            if actions.busy { return }
                            actions.run("Invitation taken back", then: reload) { try await Site.send("DELETE", "/api/groups/\(g.id)/advisor-invites/\(p.id)") }
                        }
                    }
                }
            }
            HStack(spacing: 6) {
                Field(label: "", text: friendsLimited($q, 60), placeholder: "Teacher's name").autocorrectionDisabled()
                SecondaryButton("Find", enabled: !q.trimmingCharacters(in: .whitespaces).isEmpty && !actions.busy) { find() }.fixedSize()
            }
            if let found {
                if found.isEmpty { Muted("No teacher by that name uses MHS Today yet (or they are already in the group).", size: 13) }
                ForEach(found) { p in
                    GroupsMemberRow(p: p, role: nil) {
                        SmallButton("Invite", enabled: !actions.busy) {
                            actions.run("Invitation sent to \(p.name)", then: { self.found = nil; q = ""; await reload() }) {
                                try await Site.send("POST", "/api/groups/\(g.id)/advisor-invites", ["id": p.id])
                            }
                        }
                    }
                }
            }
        }
    }

    private func find() {
        let path = "/api/groups/\(g.id)/teachers?q=\(enc(q.trimmingCharacters(in: .whitespaces)))"
        actions.run {
            let r = try await Site.send("GET", path)
            found = (r as? [JSON])?.map(FriendsPerson.init) ?? []
        }
    }
}

private struct GroupsEditCard: View {
    let g: GroupsDetail
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    let back: () -> Void
    @State private var open = false
    @State private var name = ""
    @State private var kind = ""
    @State private var description = ""
    @State private var advisor = ""
    @State private var join = ""
    @State private var links = ""
    @State private var delete = false

    var body: some View {
        let c = g.card
        SiteCard(title: "Edit group", asideLabel: open ? "Hide" : "Edit", aside: { if !open { fill() }; open.toggle() }) {
            if open {
                Field(label: "Name", text: friendsLimited($name, 60))
                Choice(label: "Kind", options: groupsKinds, value: $kind)
                Field(label: "What it's about", text: friendsLimited($description, 600), lines: 3)
                Field(label: "Staff advisor's name (optional)", text: friendsLimited($advisor, 60))
                Choice(label: "Who can join", options: groupsJoinPolicies, value: $join)
                Field(label: "Links: one per line, as Title | https://…", text: friendsLimited($links, 2000), lines: 3)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                FlowRow {
                    SmallButton("Save changes", enabled: !name.trimmingCharacters(in: .whitespaces).isEmpty && !actions.busy) { save() }
                    LinkButton("Delete group", danger: true) { if !actions.busy { delete = true } }
                }.padding(.top, 2)
            }
        }
        .friendsConfirm("Delete \(c.name)? Its events are deleted too. This can't be undone.", shown: $delete) {
            actions.run("Group deleted", then: { back() }) { try await Site.send("DELETE", "/api/groups/\(c.id)") }
        }
        .onChange(of: g.card.name + g.card.kind + g.card.description + g.card.advisor + g.card.joinPolicy + linkText) { fill() }
    }

    private var linkText: String { g.links.map { "\($0.title) | \($0.url)" }.joined(separator: "\n") }

    private func fill() {
        let c = g.card
        name = c.name; kind = c.kind; description = c.description; advisor = c.advisor; join = c.joinPolicy; links = linkText
    }

    private func save() {
        var list: [JSON] = []
        for raw in links.split(separator: "\n", omittingEmptySubsequences: false) {
            let line = raw.trimmingCharacters(in: .whitespaces)
            if line.isEmpty { continue }
            if let i = line.lastIndex(of: "|") {
                list.append(["title": line[..<i].trimmingCharacters(in: .whitespaces), "url": line[line.index(after: i)...].trimmingCharacters(in: .whitespaces)])
            } else {
                list.append(["title": line, "url": ""])
            }
        }
        let body: JSON = ["name": name, "kind": kind, "description": description, "advisor": advisor, "joinPolicy": join, "links": list]
        let id = g.card.id
        actions.run("Group saved", then: reload) { try await Site.send("PUT", "/api/groups/\(id)", body) }
    }
}
