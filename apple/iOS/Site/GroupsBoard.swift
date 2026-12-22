import SwiftUI
import MhsCore

// A group's board (posts, replies, announcements) and polls, as the Android app's GroupsScreen.kt.

/// "just now", "5 min ago", "3 h ago", else the date (the board's own way, as on Android).
private func boardAgo(_ t: Date) -> String {
    let m = Int(Date().timeIntervalSince(t) / 60)
    if m < 1 { return "just now" }
    if m < 60 { return "\(m) min ago" }
    if m < 1440 { return "\(m / 60) h ago" }
    return t.formatted(date: .abbreviated, time: .omitted)
}

struct GroupsBoardCard: View {
    let g: GroupsCard
    let canManage: Bool
    let board: GroupsBoard?
    let error: String?
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var text = ""
    @State private var announce = false

    var body: some View {
        SiteCard(title: "Board") {
            Field(label: "", text: friendsLimited($text, 1000), placeholder: "Write a post", lines: 3)
            if canManage { CheckRow(label: "Announcement (members get a notification)", on: $announce) }
            HStack { SmallButton("Post", enabled: !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !actions.busy) { post() }; Spacer() }
                .padding(.bottom, 6)
            if let error { Notice("The board didn't load: \(error)", error: true) }
            if let board, board.posts.isEmpty { Muted("No posts yet. Say hi!") }
            ForEach(board?.posts ?? []) { p in
                Divider1()
                GroupsPostView(g: g, p: p, actions: actions, reload: reload)
            }
        }
    }

    private func post() {
        let body: JSON = ["text": text, "announcement": announce]
        let id = g.id
        actions.run("Posted", then: { text = ""; announce = false; await reload() }) {
            try await Site.send("POST", "/api/groups/\(id)/posts", body)
        }
    }
}

private struct GroupsPostView: View {
    @Environment(\.site) private var c
    let g: GroupsCard
    let p: GroupsPost
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var reply = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 8) {
                FriendsAvatarView(name: p.by.name, avatar: p.by.avatar, size: 30)
                VStack(alignment: .leading, spacing: 1) {
                    FlowRow(spacing: 6, lineSpacing: 2) {
                        Strong(p.by.name, size: 15)
                        if p.announcement { Badge(text: "Announcement", bg: c.gold, fg: c.onGold) }
                        if p.hidden { Badge(text: "Hidden after reports", bg: c.border, fg: c.text) }
                    }
                    Muted(boardAgo(p.created), size: 12)
                }
            }
            Text(p.text).font(.system(size: 15)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true).padding(.top, 2)
            ForEach(p.replies) { r in
                HStack(alignment: .top, spacing: 8) {
                    Rectangle().fill(c.border).frame(width: 2)
                    VStack(alignment: .leading, spacing: 1) {
                        FlowRow(spacing: 2, lineSpacing: 0) {
                            Text(r.by.name).font(.system(size: 13, weight: .bold)).foregroundStyle(c.text)
                            Muted(" · \(boardAgo(r.created))", size: 12)
                            if r.hidden { Badge(text: "Hidden", bg: c.border, fg: c.text).padding(.leading, 4) }
                            if r.canDelete {
                                DeleteLink(question: nil, actions: actions, reload: reload) {
                                    try await Site.send("DELETE", "/api/groups/\(g.id)/posts/\(p.id)/replies/\(r.id)")
                                }
                            }
                            if !r.mine {
                                ReportLink(kind: "reply", id: r.id, what: "\(r.by.name)'s reply", actions: actions, ref: ["group": g.id, "post": p.id, "id": r.id])
                            }
                        }
                        Text(r.text).font(.system(size: 14)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.leading, 12).padding(.top, 4)
            }
            HStack(spacing: 6) {
                Field(label: "", text: friendsLimited($reply, 1000), placeholder: "Reply…")
                SecondaryButton("Reply", enabled: !reply.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !actions.busy) { sendReply() }.fixedSize()
            }.padding(.top, 4)
            if p.canDelete || !p.mine {
                HStack(spacing: 0) {
                    if p.canDelete {
                        DeleteLink(question: "Delete this post and its replies?", actions: actions, reload: reload) {
                            try await Site.send("DELETE", "/api/groups/\(g.id)/posts/\(p.id)")
                        }
                    }
                    if !p.mine { ReportLink(kind: "post", id: p.id, what: "\(p.by.name)'s post", actions: actions, ref: ["group": g.id, "id": p.id]) }
                }
            }
        }
        .padding(p.announcement ? 8 : 0)
        .background(p.announcement ? c.current : .clear, in: RoundedRectangle(cornerRadius: 8))
        .padding(.vertical, 6)
    }

    private func sendReply() {
        let body: JSON = ["text": reply]
        let path = "/api/groups/\(g.id)/posts/\(p.id)/replies"
        actions.run(then: { reply = ""; await reload() }) { try await Site.send("POST", path, body) }
    }
}

struct GroupsPollsCard: View {
    @Environment(\.site) private var c
    let g: GroupsCard
    let canManage: Bool
    let polls: [GroupsPoll]
    @ObservedObject var actions: Actions
    let reload: () async -> Void

    var body: some View {
        SiteCard(title: "Polls") {
            if polls.isEmpty { Muted("No polls yet.") }
            ForEach(Array(polls.enumerated()), id: \.element.id) { i, p in
                if i > 0 { Divider1() }
                poll(p)
            }
            if canManage { GroupsNewPoll(g: g, actions: actions, reload: reload) }
        }
    }

    private func poll(_ p: GroupsPoll) -> some View {
        let total = p.counts.reduce(0, +)
        return VStack(alignment: .leading, spacing: 6) {
            FlowRow(spacing: 6, lineSpacing: 2) {
                Strong(p.question, size: 15)
                if p.closed { Muted("· closed", size: 13) }
                if p.hidden { Badge(text: "Hidden", bg: c.border, fg: c.text) }
            }
            ForEach(Array(p.options.enumerated()), id: \.offset) { j, o in
                let count = j < p.counts.count ? p.counts[j] : 0
                let share = total > 0 ? CGFloat(count) / CGFloat(total) : 0
                let picked = p.myVote == j
                Button {
                    actions.run(then: reload) { try await Site.send("POST", "/api/groups/\(g.id)/polls/\(p.id)/vote", ["choice": j]) }
                } label: {
                    HStack {
                        Text(o).font(.system(size: 15, weight: picked ? .bold : .regular)).foregroundStyle(c.text)
                        Spacer(minLength: 6)
                        Text("\(count)").font(.system(size: 14)).foregroundStyle(c.muted)
                    }
                    .padding(.horizontal, 12).frame(height: 40)
                    .background(alignment: .leading) {
                        GeometryReader { geo in
                            Rectangle().fill(c.primary.opacity(c.dark ? 0.25 : 0.12)).frame(width: geo.size.width * share)
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(picked ? c.primary : c.border, lineWidth: picked ? 2 : 1))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(p.closed || actions.busy)
            }
            Muted("\(total) vote\(total == 1 ? "" : "s")" + (p.myVote != nil && !p.closed ? " · tap another choice to change your vote" : ""), size: 13)
            if p.canManage || !p.mine {
                HStack(spacing: 0) {
                    if p.canManage {
                        LinkButton(p.closed ? "Reopen" : "Close") {
                            if actions.busy { return }
                            actions.run(then: reload) { try await Site.send("PUT", "/api/groups/\(g.id)/polls/\(p.id)", ["closed": !p.closed]) }
                        }
                        DeleteLink(question: "Delete this poll?", actions: actions, reload: reload) {
                            try await Site.send("DELETE", "/api/groups/\(g.id)/polls/\(p.id)")
                        }
                    }
                    if !p.mine { ReportLink(kind: "poll", id: p.id, what: "the poll \"\(p.question)\"", actions: actions, ref: ["group": g.id, "id": p.id]) }
                }
            }
        }.padding(.vertical, 6)
    }
}

private struct GroupsNewPoll: View {
    let g: GroupsCard
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var open = false
    @State private var question = ""
    @State private var options = ""

    var body: some View {
        if !open {
            HStack { LinkButton("Start a poll") { open = true }; Spacer() }
        } else {
            let list = options.split(separator: "\n", omittingEmptySubsequences: false)
                .map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
            Divider1()
            Field(label: "Question", text: friendsLimited($question, 200))
            Field(label: "Choices (one per line)", text: friendsLimited($options, 1000), lines: 4)
            FlowRow {
                SmallButton("Start the poll", enabled: !question.trimmingCharacters(in: .whitespaces).isEmpty && list.count >= 2 && !actions.busy) {
                    let body: JSON = ["question": question, "options": list]
                    let id = g.id
                    actions.run("Poll started", then: { question = ""; options = ""; open = false; await reload() }) {
                        try await Site.send("POST", "/api/groups/\(id)/polls", body)
                    }
                }
                SecondaryButton("Cancel") { open = false }
            }.padding(.top, 2)
        }
    }
}
