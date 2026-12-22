import SwiftUI
import WidgetKit
import MhsCore

@main
struct MhsWatchWidgetBundle: WidgetBundle {
    var body: some Widget { WatchClassWidget() }
}

struct WatchEntry: TimelineEntry {
    let date: Date
    let short: String, title: String, next: String?
    let until: Date?
    let relevant: Bool
    var first: String? = nil // no more school today: "First: Chemistry · 7:45 AM" (next is then "Back tomorrow · Day C")
    var relevance: TimelineEntryRelevance? { relevant && until != nil ? TimelineEntryRelevance(score: 10, duration: until!.timeIntervalSince(date)) : nil }
}

/// A watch-face complication and Smart Stack card: the block you're in with a live countdown. With the class timer
/// turned on, the Smart Stack also raises it while a class is on (relevance), like the iPhone's Live Activity.
struct WatchProvider: TimelineProvider {
    func placeholder(in context: Context) -> WatchEntry { WatchEntry(date: .now, short: "Chemistry", title: "Hour 3 – Chemistry", next: nil, until: .now.addingTimeInterval(1800), relevant: false) }
    func getSnapshot(in context: Context, completion: @escaping (WatchEntry) -> Void) { completion(entries().first ?? placeholder(in: context)) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<WatchEntry>) -> Void) {
        let done = Handoff(call: completion)
        Task {
            // nothing saved yet: the calendar is public, so get it here instead of waiting for the app to be opened
            if MhsEnv.repo.load().timeline() == nil { _ = await MhsEnv.repo.sync() }
            let e = entries()
            let none = [WatchEntry(date: .now, short: "MHS Today", title: "MHS Today", next: "Getting the calendar…", until: nil, relevant: false)]
            done.call(Timeline(entries: e.isEmpty ? none : e, policy: .after(.now.addingTimeInterval(e.isEmpty ? 15 * 60 : 6 * 3600))))
        }
    }
    private func entries() -> [WatchEntry] {
        let snap = MhsEnv.repo.load()
        guard let tl = snap.timeline() else { return [] }
        return tl.entries.prefix(60).map { e in
            let back = tl.mode.backLines(e.state)
            return WatchEntry(date: e.start ?? .now, short: e.state.className ?? e.state.short, title: e.state.title, next: back?.back ?? e.state.nextShort,
                              until: e.until, relevant: snap.options.classTimer && e.state.current != nil, first: back?.first)
        }
    }
}

struct WatchClassWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "WatchClass", provider: WatchProvider()) { e in
            WatchClassView(entry: e).containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("MHS Today")
        .description("The block you're in with a live countdown.")
        .supportedFamilies([.accessoryCircular, .accessoryRectangular, .accessoryInline, .accessoryCorner])
    }
}

struct WatchClassView: View {
    @Environment(\.widgetFamily) var family
    let entry: WatchEntry
    private var range: ClosedRange<Date>? { entry.until.map { entry.date...max($0, entry.date.addingTimeInterval(1)) } }

    var body: some View {
        switch family {
        case .accessoryInline:
            if let r = range { Text("\(entry.short) · \(Text(timerInterval: r, countsDown: true))") } else { Text(entry.short) }
        case .accessoryCorner:
            if let r = range {
                Text(timerInterval: r, countsDown: true, showsHours: false).widgetCurvesContent().widgetLabel(entry.short)
            } else { Text("MHS").widgetLabel(entry.short) }
        case .accessoryCircular:
            if let r = range { Text(timerInterval: r, countsDown: true, showsHours: false).font(.caption2).monospacedDigit().multilineTextAlignment(.center) }
            else { Text("MHS") }
        default:
            VStack(alignment: .leading, spacing: 2) {
                Text(entry.short).font(.headline).widgetAccentable().lineLimit(1)
                if let r = range { Text(timerInterval: r, countsDown: true).font(.title3.monospacedDigit()) }
                if let n = entry.next { Text(n).font(.caption2).lineLimit(1) }
                if range == nil, let f = entry.first { Text(f).font(.caption2).lineLimit(1) }
            }.frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}
