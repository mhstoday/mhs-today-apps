import SwiftUI
import MhsCore

// The building blocks of the site pages built into the app, as in the Android app's ui/site/SiteUi.kt:
// a Loader (the page's data, the saved copy offline), Actions (a change, with "Saved" or what went wrong),
// LoadedPage (pull to refresh, the offline / error / sign-in line, then the cards), and a few form pieces.

/// A page's data: loaded when the page opens, again on pull-to-refresh and when the app comes back.
@MainActor
final class Loader<T>: ObservableObject {
    @Published private(set) var value: T?
    @Published private(set) var error: String?
    @Published private(set) var loading = false
    @Published private(set) var savedAt: Date?
    @Published private(set) var needsSignIn = false
    private let fetch: (Fetch) async throws -> T

    init(_ fetch: @escaping (Fetch) async throws -> T) { self.fetch = fetch }

    func reload() async {
        if loading { return }
        loading = true
        let f = Fetch()
        do {
            value = try await fetch(f)
            savedAt = f.savedAt
            error = nil
            needsSignIn = false
        } catch SiteError.notSignedIn {
            needsSignIn = true
            error = SiteError.notSignedIn.localizedDescription
        } catch {
            self.error = error.localizedDescription
        }
        loading = false
    }
}

/// What a Loader's fetch gets: GETs that remember whether any answer was the saved copy.
@MainActor
final class Fetch {
    private(set) var savedAt: Date?
    func get(_ path: String) async throws -> Any {
        let r = try await Site.get(path)
        if let at = r.savedAt { savedAt = min(savedAt ?? at, at) }
        return r.value
    }
    func obj(_ path: String) async throws -> JSON { try await get(path) as? JSON ?? [:] }
    func arr(_ path: String) async throws -> [JSON] { try await get(path) as? [JSON] ?? [] }
    /// `block`'s answer, or nil when it fails (but not when the session ended).
    func maybe<R>(_ block: () async throws -> R) async throws -> R? {
        do { return try await block() } catch SiteError.notSignedIn { throw SiteError.notSignedIn } catch { return nil }
    }
}

/// Runs a change (save, delete, check off), saying what went wrong if it fails; `then` on success.
@MainActor
final class Actions: ObservableObject {
    @Published private(set) var busy = false
    @Published var toast: String?

    func say(_ text: String) {
        toast = text
        let shown = text
        Task { try? await Task.sleep(for: .seconds(text.count > 60 ? 4 : 2.5)); if toast == shown { toast = nil } }
    }

    func run(_ done: String? = nil, then: @escaping () async -> Void = {}, _ block: @escaping () async throws -> Void) {
        busy = true
        Task {
            do {
                try await block()
                // (the demo sends nothing: say so, rather than "Saved" with nothing changing)
                if Demo.on { say("Demo: nothing is saved") } else if let done { say(done) }
                await then()
            } catch {
                say(error.localizedDescription)
            }
            busy = false
        }
    }
}

/// A page with data: pull down to refresh, the offline / error / sign-in line at the top, then the cards.
struct LoadedPage<T, Content: View>: View {
    @Environment(\.site) private var c
    @Environment(\.scenePhase) private var phase
    @ObservedObject var loader: Loader<T>
    @ObservedObject var actions: Actions
    var onSignIn: () -> Void = {}
    @ViewBuilder var content: (T) -> Content

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                if loader.needsSignIn { SignInCard(onSignIn: onSignIn) }
                else if let e = loader.error, loader.value == nil {
                    Notice(e, error: true) { LinkButton("Try again") { Task { await loader.reload() } } }
                } else if let at = loader.savedAt { Notice("Offline · showing the copy saved \(ago(at))") }
                if loader.value == nil && loader.error == nil { Muted("Loading…").padding(24) }
                if let v = loader.value { content(v) }
                Spacer(minLength: 24)
            }
            .padding(.horizontal, 14).padding(.vertical, 12).frame(maxWidth: .infinity)
        }
        .defaultScrollAnchor(debugScrollAnchor)
        .background(c.bg)
        .refreshable { await loader.reload() }
        .task { await loader.reload() }
        .onChange(of: phase) { _, p in if p == .active { Task { await loader.reload() } } }
        .overlay(alignment: .bottom) { ToastView(text: actions.toast) }
    }
}

struct SignInCard: View {
    @Environment(\.site) private var c
    let onSignIn: () -> Void
    var body: some View {
        SiteCard {
            Text("Sign in to see this").font(.system(size: 18, weight: .bold)).foregroundStyle(c.text)
            Muted("Your classes, assignments, events and friends are on your MHS Today account.")
            SmallButton("Sign in", action: onSignIn).padding(.top, 4)
        }
    }
}

/// The short message at the bottom ("Saved", what went wrong), like Android's toast.
struct ToastView: View {
    let text: String?
    var body: some View {
        if let text {
            Text(text).font(.system(size: 14)).foregroundStyle(.white).multilineTextAlignment(.center)
                .padding(.horizontal, 16).padding(.vertical, 10)
                .background(Color.black.opacity(0.82), in: Capsule())
                .padding(.horizontal, 24).padding(.bottom, 16)
                .transition(.opacity).allowsHitTesting(false)
        }
    }
}

// MARK: form pieces (the site's inputs)

/// A labelled text field in the site's style.
struct Field: View {
    @Environment(\.site) private var c
    let label: String
    @Binding var text: String
    var placeholder = ""
    var lines = 1
    var keyboard: UIKeyboardType = .default

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            if !label.isEmpty { Text(label).font(.system(size: 13, weight: .semibold)).foregroundStyle(c.muted) }
            Group {
                if lines > 1 { TextField(placeholder, text: $text, axis: .vertical).lineLimit(lines...max(lines, 8)) }
                else { TextField(placeholder, text: $text) }
            }
            .keyboardType(keyboard)
            .font(.system(size: 15)).foregroundStyle(c.text)
            .padding(.horizontal, 10).padding(.vertical, 8)
            .background(c.bg, in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(c.border, lineWidth: 1))
        }
    }
}

/// A checkbox row.
struct CheckRow: View {
    @Environment(\.site) private var c
    let label: String
    @Binding var on: Bool
    var body: some View {
        Button { on.toggle() } label: {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: on ? "checkmark.square.fill" : "square").font(.system(size: 18)).foregroundStyle(on ? c.primary : c.muted)
                Text(label).font(.system(size: 14)).foregroundStyle(c.text).multilineTextAlignment(.leading)
                Spacer(minLength: 0)
            }.contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}

/// A choice from a short list, as a menu.
struct Choice: View {
    @Environment(\.site) private var c
    let label: String
    let options: [(key: String, label: String)]
    @Binding var value: String
    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            if !label.isEmpty { Text(label).font(.system(size: 13, weight: .semibold)).foregroundStyle(c.muted) }
            Menu {
                ForEach(options, id: \.key) { o in Button(o.label) { value = o.key } }
            } label: {
                HStack {
                    Text(options.first { $0.key == value }?.label ?? "Choose…").font(.system(size: 15)).foregroundStyle(c.text)
                    Spacer(minLength: 4)
                    Image(systemName: "chevron.up.chevron.down").font(.system(size: 12)).foregroundStyle(c.muted)
                }
                .padding(.horizontal, 10).padding(.vertical, 8)
                .background(c.bg, in: RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(c.border, lineWidth: 1))
            }
        }
    }
}

/// A date picker in the site's style ("yyyy-MM-dd" text, as the site sends dates).
struct DateField: View {
    @Environment(\.site) private var c
    let label: String
    @Binding var ymd: String
    var body: some View {
        let f = DateField.format
        let binding = Binding<Date>(get: { f.date(from: ymd) ?? Date() }, set: { ymd = f.string(from: $0) })
        HStack {
            Text(label).font(.system(size: 13, weight: .semibold)).foregroundStyle(c.muted)
            Spacer(minLength: 4)
            DatePicker("", selection: binding, displayedComponents: .date).labelsHidden()
        }
    }
    static let format: DateFormatter = {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"; return f
    }()
}

/// A thin line between rows.
struct Divider1: View {
    @Environment(\.site) private var c
    var body: some View { Rectangle().fill(c.border).frame(height: 1) }
}

/// "Delete" with an "are you sure?" first, as the site does.
struct DeleteLink: View {
    let question: String?
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    let block: () async throws -> Void
    @State private var asking = false
    var body: some View {
        LinkButton("Delete", danger: true) { if actions.busy { return }; if question == nil { go() } else { asking = true } }
            .confirmationDialog(question ?? "", isPresented: $asking, titleVisibility: .visible) {
                Button("Delete", role: .destructive) { go() }
            }
    }
    private func go() { actions.run(then: reload, block) }
}

/// "Report" for something someone else posted (admins look at it; they don't say who reported it).
struct ReportLink: View {
    let kind: String, id: String, what: String
    @ObservedObject var actions: Actions
    var ref: JSON? = nil
    @State private var open = false
    static let reasons: [(key: String, label: String)] = [("mean", "Mean or bullying"), ("inappropriate", "Inappropriate"),
        ("spam", "Spam or nonsense"), ("private", "Shares someone's private info"), ("other", "Something else")]
    var body: some View {
        LinkButton("Report") { open = true }
            .confirmationDialog("Report this? Admins will look at \(what). They won't tell anyone who reported it.",
                                isPresented: $open, titleVisibility: .visible) {
                ForEach(ReportLink.reasons, id: \.key) { r in Button(r.label) { send(r.key) } }
                Button("Cancel", role: .cancel) {}
            }
    }
    private func send(_ reason: String) {
        let a = actions
        let body: JSON = ["kind": kind, "ref": ref ?? ["id": id], "reason": reason, "note": ""]
        a.run {
            let r = try await Site.send("POST", "/api/reports", body)
            let already = (r as? JSON)?.bool("already") == true
            await MainActor.run { a.say(already ? "You already reported this. Admins will take a look." : "Thanks for telling us. Admins will take a look.") }
        }
    }
}
