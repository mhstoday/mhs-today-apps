import SwiftUI
import WidgetKit
import ActivityKit
import MhsCore

@main
struct MhsWidgetBundle: WidgetBundle {
    var body: some Widget {
        SimpleModeWidget()
        ClassTimerLiveActivity()
    }
}

// MARK: Home and lock screen widgets: Simple mode, redrawn at each bell from the saved copy (no internet needed)

struct SimpleEntry: TimelineEntry {
    let date: Date
    let title: String, short: String, next: String?, dayLine: String
    let until: Date?
    let blockColor: UInt32?
    let signedIn: Bool
    let options: Options
    let empty: Bool
    var relevance: TimelineEntryRelevance? { until != nil && options.classTimer ? TimelineEntryRelevance(score: 10, duration: until!.timeIntervalSince(date)) : nil }
}

struct SimpleProvider: TimelineProvider {
    func placeholder(in context: Context) -> SimpleEntry {
        SimpleEntry(date: .now, title: "Hour 3 – Chemistry", short: "Chemistry", next: "Next: Hour 4 · 10:56 AM", dayLine: "Day C",
                    until: .now.addingTimeInterval(38 * 60), blockColor: 0xC62828, signedIn: true, options: Options(), empty: false)
    }
    func getSnapshot(in context: Context, completion: @escaping (SimpleEntry) -> Void) {
        // the widget gallery shows a real-looking sample until there is a saved calendar
        let first = entries(from: .now).first
        completion(first.map { $0.empty && context.isPreview ? placeholder(in: context) : $0 } ?? placeholder(in: context))
    }
    func getTimeline(in context: Context, completion: @escaping (Timeline<SimpleEntry>) -> Void) {
        // nothing saved yet (the app was never opened, or its copy can't be reached): the school calendar is
        // public, so the widget gets it itself rather than asking you to open the app
        let done = Handoff(call: completion), sample = placeholder(in: context)
        Task {
            let missing = MhsEnv.repo.load().timeline(now: .now) == nil
            if missing { _ = await MhsEnv.repo.sync() }
            let list = entries(from: .now)
            let ok = list.first?.empty == false
            // asked again at the end of the saved timeline (about three days), or sooner when the app saves new data;
            // with no calendar yet (no connection), again in a few minutes
            done.call(Timeline(entries: list.isEmpty ? [sample] : list, policy: .after(.now.addingTimeInterval(ok ? 6 * 3600 : 15 * 60))))
        }
    }

    private func entries(from now: Date) -> [SimpleEntry] {
        let snap = MhsEnv.repo.load()
        guard let tl = snap.timeline(now: now) else {
            return [SimpleEntry(date: now, title: "MHS Today", short: "MHS Today", next: "Getting the school calendar…", dayLine: "", until: nil, blockColor: nil,
                                signedIn: false, options: snap.options, empty: true)]
        }
        return tl.entries.prefix(60).map { e in
            let st = e.state
            return SimpleEntry(date: e.start ?? now, title: st.title, short: st.className ?? st.short, next: st.nextShort,
                               dayLine: st.day.dayLetter.map { "Day \($0)" } ?? "", until: e.until, blockColor: st.block.flatMap { Bell.blockColors[$0] },
                               signedIn: snap.signedIn, options: snap.options, empty: false)
        }
    }
}

struct SimpleModeWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "SimpleMode", provider: SimpleProvider()) { e in
            SimpleWidgetView(entry: e).containerBackground(for: .widget) { Palette.background(e.options.theme) }
        }
        .configurationDisplayName("MHS Today")
        .description("The block you're in, a live countdown and what's next. Works offline.")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular, .accessoryCircular, .accessoryInline])
    }
}

struct SimpleWidgetView: View {
    @Environment(\.widgetFamily) var family
    let entry: SimpleEntry

    var body: some View {
        let fg = Palette.foreground(entry.options.theme), accent = Palette.accent(entry.options.accent, theme: entry.options.theme)
        switch family {
        case .accessoryInline:
            if let u = entry.until { Text("\(entry.short) · \(Text(timerInterval: entry.date...max(u, entry.date.addingTimeInterval(1)), countsDown: true))") } else { Text(entry.short) }
        case .accessoryCircular:
            if let u = entry.until {
                let r = entry.date...max(u, entry.date.addingTimeInterval(1))
                ProgressView(timerInterval: r, countsDown: true) {
                    Text(entry.short.prefix(3))
                } currentValueLabel: {
                    Text(timerInterval: r, countsDown: true, showsHours: false).font(.caption2).monospacedDigit()
                }.progressViewStyle(.circular)
            } else { Text("MHS") }
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 2) {
                Text(entry.short).font(.headline).widgetAccentable().lineLimit(1)
                if let u = entry.until {
                    Text(timerInterval: entry.date...max(u, entry.date.addingTimeInterval(1)), countsDown: true).font(.title3.monospacedDigit())
                }
                if let n = entry.next { Text(n).font(.caption2).lineLimit(1) }
            }.frame(maxWidth: .infinity, alignment: .leading)
        default:
            VStack(alignment: .leading, spacing: 4) {
                if family == .systemMedium || !entry.dayLine.isEmpty { Text(entry.dayLine).font(.caption).foregroundStyle(fg.opacity(0.7)) }
                HStack(spacing: 6) {
                    if let c = entry.blockColor { Circle().fill(Color(hex: c)).frame(width: 10, height: 10) }
                    Text(family == .systemSmall ? entry.short : entry.title).font(.headline).foregroundStyle(accent).lineLimit(2)
                }
                if let u = entry.until {
                    Text(timerInterval: entry.date...max(u, entry.date.addingTimeInterval(1)), countsDown: true)
                        .font(.system(size: family == .systemSmall ? 34 : 44, weight: .bold, design: .rounded)).monospacedDigit()
                        .foregroundStyle(fg).minimumScaleFactor(0.6).lineLimit(1)
                }
                if let n = entry.next, entry.options.next { Text(n).font(.footnote).foregroundStyle(fg.opacity(0.85)).lineLimit(2) }
                Spacer(minLength: 0)
            }.frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

// MARK: The class timer's Live Activity: lock screen, Dynamic Island, and the paired Apple Watch's Smart Stack

struct ClassTimerLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: ClassTimerAttributes.self) { context in
            LockScreenTimer(state: context.state).environment(\.colorScheme, .dark) // white text on the dark tint, in light mode too
                .activityBackgroundTint(.black.opacity(0.85)).activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            let s = context.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    HStack(spacing: 6) {
                        if let c = s.blockColor { Circle().fill(Color(hex: c)).frame(width: 10, height: 10) }
                        Text(s.title).font(.headline).lineLimit(1)
                    }
                }
                DynamicIslandExpandedRegion(.trailing) {
                    CountdownText(from: s.start, until: s.end).font(.title2.bold().monospacedDigit()).frame(width: 90, alignment: .trailing)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(alignment: .leading, spacing: 4) {
                        if s.hasProgress { ProgressView(timerInterval: s.start...s.end, countsDown: false) { EmptyView() } currentValueLabel: { EmptyView() } }
                        if let n = s.next { Text(n).font(.footnote).foregroundStyle(.secondary) }
                    }
                }
            } compactLeading: {
                if let c = s.blockColor { Circle().fill(Color(hex: c)).frame(width: 12, height: 12) } else { Image(systemName: "clock") }
            } compactTrailing: {
                CountdownText(from: s.start, until: s.end).monospacedDigit().frame(width: 52)
            } minimal: {
                Image(systemName: "clock")
            }
        }
    }
}

struct LockScreenTimer: View {
    let state: ClassTimerAttributes.ContentState
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        if let c = state.blockColor { Circle().fill(Color(hex: c)).frame(width: 10, height: 10) }
                        Text(state.title).font(.headline).lineLimit(1)
                    }
                    Text(state.subtitle).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                CountdownText(from: state.start, until: state.end).font(.system(size: 34, weight: .bold, design: .rounded).monospacedDigit())
            }
            if state.hasProgress { ProgressView(timerInterval: state.start...state.end, countsDown: false) { EmptyView() } currentValueLabel: { EmptyView() } }
            if let n = state.next { Text(n).font(.footnote).foregroundStyle(.secondary) }
        }.padding()
    }
}
