import SwiftUI
import WidgetKit
import MhsCore

@main
struct MhsWatchApp: App {
    @StateObject private var model = WatchModel()
    var body: some Scene {
        WindowGroup { WatchRoot().environmentObject(model).task { await model.start() } }
    }
}

/// The watch's own copy of the data. It syncs over the network itself (the calendar is public), and gets the
/// session and options from the iPhone (WatchLink), so signing in on the phone signs the watch in too.
@MainActor
final class WatchModel: ObservableObject {
    @Published private(set) var snap = Snapshot()
    private let repo = MhsEnv.repo
    init() { snap = repo.load() }

    func start() async {
        Api.userAgent = "MHS-Today-Watch/\(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1") (watchOS)"
        WatchLink.shared.onReceive = { [weak self] token, options in
            Task { @MainActor in await self?.received(token: token, options: options) }
        }
        WatchLink.shared.activate()
        await refresh()
    }

    func refresh() async {
        await repo.sync()
        snap = repo.load()
        WidgetCenter.shared.reloadAllTimelines()
    }

    private func received(token: String?, options: Options?) async {
        if let options { repo.setOptions(options) }
        if token != repo.token {
            if let token { _ = await repo.link(token) } else { repo.forget(ended: false) }
        }
        snap = repo.load()
        WidgetCenter.shared.reloadAllTimelines()
    }

    func setOptions(_ o: Options) {
        repo.setOptions(o)
        snap = repo.load()
        WidgetCenter.shared.reloadAllTimelines()
    }
}

struct WatchRoot: View {
    @EnvironmentObject var model: WatchModel
    var body: some View {
        TabView {
            WatchNow()
            WatchSchedule()
            WatchSettings()
        }.tabViewStyle(.verticalPage)
    }
}

/// Simple mode on the wrist: the block you're in, a live countdown and what's next.
struct WatchNow: View {
    @EnvironmentObject var model: WatchModel
    var body: some View {
        let o = model.snap.options
        let accent = Palette.accent(o.accent)
        TimelineView(.periodic(from: .now, by: 1)) { ctx in
            if let st = model.snap.state(now: ctx.date) {
                VStack(spacing: 4) {
                    if o.date { Text(st.day.dayLetter.map { "Day \($0)" } ?? st.now.date.longText).font(.caption2).foregroundStyle(.secondary) }
                    HStack(spacing: 5) {
                        if let c = Color.block(st.block) { Circle().fill(c).frame(width: 8, height: 8) }
                        Text(st.className ?? st.short).font(.headline).foregroundStyle(accent).lineLimit(1).minimumScaleFactor(0.6)
                    }
                    if let left = st.left {
                        Text(o.minutes ? SimpleMode.minutesText(left) : SimpleMode.countdown(left))
                            .font(.system(size: 40, weight: .bold, design: .rounded)).monospacedDigit().minimumScaleFactor(0.5).lineLimit(1)
                        Text(st.leftLabel).font(.caption2).foregroundStyle(.secondary)
                    } else if st.title != (st.className ?? st.short) { Text(st.title).font(.footnote).multilineTextAlignment(.center) } // (not "Weekend" twice)
                    // no more school today: when it's back and your first class then (as the iPhone widgets say it)
                    if let cal = model.snap.calendar, let back = SimpleMode(calendar: cal, classes: model.snap.classes, h24: o.h24).backLines(st) {
                        Text(back.back).font(.footnote.bold()).multilineTextAlignment(.center).lineLimit(2)
                        if let f = back.first { Text(f).font(.caption2).foregroundStyle(.secondary).multilineTextAlignment(.center).lineLimit(2) }
                    } else if o.next, let n = st.nextShort ?? st.next { Text(n).font(.caption2).foregroundStyle(.secondary).multilineTextAlignment(.center).lineLimit(2) }
                }
            } else { ProgressView() }
        }
    }
}

struct WatchSchedule: View {
    @EnvironmentObject var model: WatchModel
    var body: some View {
        let o = model.snap.options
        if let cal = model.snap.calendar, let st = model.snap.state() {
            let mode = SimpleMode(calendar: cal, classes: model.snap.classes, h24: o.h24)
            List(Array(st.schedule.enumerated()), id: \.offset) { _, r in
                VStack(alignment: .leading, spacing: 1) {
                    Text(r.name).font(.footnote).fontWeight(r.now ? .bold : .regular).lineLimit(2)
                    Text("\(mode.fmtTime(r.start)) – \(mode.fmtTime(r.end))").font(.caption2).foregroundStyle(.secondary)
                }.opacity(r.done && !r.now ? 0.5 : 1)
            }.overlay { if st.schedule.isEmpty { Text(st.title).font(.footnote) } }
        } else { ProgressView() }
    }
}

struct WatchSettings: View {
    @EnvironmentObject var model: WatchModel
    var body: some View {
        let o = model.snap.options
        List {
            Toggle("Class timer", isOn: Binding(get: { o.classTimer }, set: { var n = o; n.classTimer = $0; model.setOptions(n) }))
            Text("Shows your class and time left in the Smart Stack. Turn it on or off here or on the iPhone.").font(.caption2).foregroundStyle(.secondary)
            Toggle("Seconds", isOn: Binding(get: { o.seconds }, set: { var n = o; n.seconds = $0; model.setOptions(n) }))
            Toggle("24-hour clock", isOn: Binding(get: { o.h24 }, set: { var n = o; n.h24 = $0; model.setOptions(n) }))
            Toggle("Minutes only", isOn: Binding(get: { o.minutes }, set: { var n = o; n.minutes = $0; model.setOptions(n) }))
            Text(model.snap.signedIn ? "Signed in as \(model.snap.userName ?? "you")" : "Sign in on the iPhone app to see your classes.").font(.caption2)
        }
    }
}
