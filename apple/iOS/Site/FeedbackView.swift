import SwiftUI
import MhsCore

// Feedback (feedback.js), as in the Android app's FeedbackScreen: send a bug, idea or question; see what you
// sent and the answers.

private let feedbackTypes: [(key: String, label: String)] = [
    ("bug", "🐞 Something's broken"), ("idea", "💡 An idea"), ("question", "❓ A question"), ("other", "💬 Something else"),
]
private let feedbackStatus = ["new": "Sent", "seen": "Seen", "done": "Done"]

private struct FeedbackReply { let by: String; let at: Date?; let text: String }
private struct FeedbackItem {
    let id: String, type: String, message: String, created: Date?, status: String, unread: Bool, replies: [FeedbackReply]
    init(_ f: JSON) {
        id = f.string("id"); type = f.string("type"); message = f.string("message"); created = f.date("created")
        status = f.string("status"); unread = f.bool("unread")
        replies = f.objs("replies").map { FeedbackReply(by: $0.string("by"), at: $0.date("at"), text: $0.string("text")) }
    }
}

private let feedbackWhen: DateFormatter = {
    let f = DateFormatter(); f.locale = Locale(identifier: "en_US"); f.dateFormat = "MMM d, h:mm a"; return f
}()
private func feedbackWhenText(_ d: Date?) -> String { feedbackWhen.string(from: d ?? Date(timeIntervalSince1970: 0)) }

struct FeedbackView: View {
    @Environment(\.site) private var c
    @EnvironmentObject var model: AppModel
    let go: (RootView.Screen) -> Void

    @StateObject private var loader = Loader<[FeedbackItem]> { f in
        guard Demo.on || MhsEnv.repo.token != nil else { throw SiteError.notSignedIn }
        return try await f.arr("/api/feedback").map(FeedbackItem.init)
    }
    @StateObject private var actions = Actions()
    @State private var type = ""
    @State private var message = ""

    var body: some View {
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { list in
            PageTitle(text: "Feedback", sub: "Found a bug? Have an idea? Tell us.")
            SiteCard(title: "Send feedback") {
                ForEach(feedbackTypes, id: \.key) { t in
                    Button { type = t.key } label: {
                        HStack(spacing: 10) {
                            Image(systemName: type == t.key ? "largecircle.fill.circle" : "circle")
                                .font(.system(size: 20)).foregroundStyle(type == t.key ? c.primary : c.muted)
                            Text(t.label).font(.system(size: 15)).foregroundStyle(c.text)
                            Spacer(minLength: 0)
                        }.frame(minHeight: 36).contentShape(Rectangle())
                    }.buttonStyle(.plain)
                }
                Field(label: "What's up?", text: $message, lines: 4)
                    .onChange(of: message) { if message.count > 2000 { message = String(message.prefix(2000)) } }
                SmallButton("Send", enabled: !type.isEmpty && message.trimmingCharacters(in: .whitespacesAndNewlines).count >= 3 && !actions.busy) {
                    let body: JSON = ["type": type, "message": message, "page": "/app"]
                    let l = loader
                    actions.run("Thanks! We got it.", then: { type = ""; message = ""; await l.reload() }) {
                        try await Site.send("POST", "/api/feedback", body)
                    }
                }.padding(.top, 4)
            }
            SiteCard(title: "What you've sent") {
                if list.isEmpty { Muted("Nothing yet. We'd love to hear from you.") }
                ForEach(Array(list.enumerated()), id: \.offset) { i, f in
                    if i > 0 { Divider1() }
                    row(f)
                }
            }
        }
        .onChange(of: model.snap.signedIn) { Task { await loader.reload() } }
    }

    private func row(_ f: FeedbackItem) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 4) {
                Strong(feedbackTypes.first { $0.key == f.type }?.label ?? f.type, size: 15).frame(maxWidth: .infinity, alignment: .leading)
                if f.unread { Badge(text: "New reply", bg: c.gold, fg: c.onGold) }
                switch f.status {
                case "done": Badge(text: feedbackStatus["done"]!, bg: c.ok, fg: c.card)
                case "seen": Badge(text: feedbackStatus["seen"]!, bg: c.primary, fg: c.onPrimary)
                default: Badge(text: feedbackStatus[f.status] ?? f.status, bg: c.border, fg: c.text)
                }
            }
            Text(f.message).font(.system(size: 15)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true)
            Muted(feedbackWhenText(f.created), size: 12)
            ForEach(Array(f.replies.enumerated()), id: \.offset) { _, r in
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(r.by) · \(feedbackWhenText(r.at))").font(.system(size: 14)).foregroundStyle(c.muted)
                    Text(r.text).font(.system(size: 14)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true)
                }
                .padding(8).frame(maxWidth: .infinity, alignment: .leading)
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(c.border, lineWidth: 1))
                .padding(.leading, 12).padding(.top, 6)
            }
        }.padding(.vertical, 6)
    }
}
