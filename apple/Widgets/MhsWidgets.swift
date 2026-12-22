import SwiftUI
import WidgetKit
import ActivityKit
import MhsCore

@main
struct MhsWidgetBundle: WidgetBundle {
    var body: some Widget {
        SimpleModeWidget()
        ScheduleWidget()
        WeekWidget()
        ClassTimerLiveActivity()
    }
}

// MARK: Home and lock screen widgets, redrawn at each bell from the saved copy (no internet needed).
// What they show is worked out in WidgetViews/WidgetContent.swift; the views are in WidgetViews/WidgetViews.swift.

struct SimpleEntry: TimelineEntry {
    let date: Date
    let content: WidgetContent
    var relevance: TimelineEntryRelevance? {
        guard let u = content.until, content.options.classTimer else { return nil }
        return TimelineEntryRelevance(score: 10, duration: u.timeIntervalSince(date))
    }
}

struct SimpleProvider: TimelineProvider {
    func placeholder(in context: Context) -> SimpleEntry { SimpleEntry(date: .now, content: .sample()) }
    func getSnapshot(in context: Context, completion: @escaping (SimpleEntry) -> Void) {
        // the widget gallery shows a real-looking sample until there is a saved calendar
        let first = entries(from: .now).first
        completion(first.map { $0.content.empty && context.isPreview ? placeholder(in: context) : $0 } ?? placeholder(in: context))
    }
    func getTimeline(in context: Context, completion: @escaping (Timeline<SimpleEntry>) -> Void) {
        // nothing saved yet (the app was never opened, or its copy can't be reached): the school calendar is
        // public, so the widget gets it itself rather than asking you to open the app
        let done = Handoff(call: completion), sample = placeholder(in: context)
        Task {
            let missing = MhsEnv.repo.load().timeline(now: .now) == nil
            if missing { _ = await MhsEnv.repo.sync() }
            let list = entries(from: .now)
            let ok = list.first?.content.empty == false
            // asked again at the end of the saved timeline (about three days), or sooner when the app saves new data;
            // with no calendar yet (no connection), again in a few minutes
            done.call(Timeline(entries: list.isEmpty ? [sample] : list, policy: .after(.now.addingTimeInterval(ok ? 6 * 3600 : 15 * 60))))
        }
    }

    private func entries(from now: Date) -> [SimpleEntry] {
        let snap = MhsEnv.repo.load()
        guard let tl = snap.timeline(now: now) else { return [SimpleEntry(date: now, content: .waiting(now, options: snap.options))] }
        return tl.entries.prefix(60).map { e in
            SimpleEntry(date: e.start ?? now, content: .make(e, mode: tl.mode, options: snap.options, now: now))
        }
    }
}

struct SimpleModeWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "SimpleMode", provider: SimpleProvider()) { e in
            SimpleWidgetView(entry: e).containerBackground(for: .widget) { Palette.background(e.content.options.theme) }
        }
        .configurationDisplayName("Right now")
        .description("The block you're in, a live countdown and what's next. After school: when school is back and your first class.")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular, .accessoryCircular, .accessoryInline])
    }
}

struct ScheduleWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "DaySchedule", provider: SimpleProvider()) { e in
            ScheduleWidgetView(entry: e).containerBackground(for: .widget) { Palette.background(e.content.options.theme) }
        }
        .configurationDisplayName("Today's schedule")
        .description("Every block of the day with its times and the one you're in. After school it shows the next school day.")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

struct WeekWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "WeekAhead", provider: SimpleProvider()) { e in
            WeekWidgetView(entry: e).containerBackground(for: .widget) { Palette.background(e.content.options.theme) }
        }
        .configurationDisplayName("Week ahead")
        .description("The day letter of each weekday, days off and unusual schedules.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

struct ScheduleWidgetView: View {
    @Environment(\.widgetFamily) var family
    let entry: SimpleEntry
    var body: some View {
        if family == .systemLarge { ScheduleLargeView(c: entry.content) } else { ScheduleMediumView(c: entry.content) }
    }
}

struct WeekWidgetView: View {
    @Environment(\.widgetFamily) var family
    let entry: SimpleEntry
    var body: some View {
        if family == .systemSmall { WeekSmallView(c: entry.content) } else { WeekMediumView(c: entry.content) }
    }
}

struct SimpleWidgetView: View {
    @Environment(\.widgetFamily) var family
    let entry: SimpleEntry

    var body: some View {
        let c = entry.content
        // with no more school today the lock screen says when it's back: "Back Monday · Day C"
        let backLine = c.back.map { "Back \($0.when == "Tomorrow" ? "tomorrow" : $0.when)" + ($0.letter.map { " · Day \($0)" } ?? "") }
        let name = c.empty ? "MHS Today" : (c.inSession ? c.short : c.offTitle)
        switch family {
        case .accessoryInline:
            if let u = c.until, c.inSession { Text("\(name) · \(Text(timerInterval: c.date...max(u, c.date.addingTimeInterval(1)), countsDown: true))") }
            else { Text(backLine ?? name) }
        case .accessoryCircular:
            if let u = c.until, c.inSession {
                let r = c.date...max(u, c.date.addingTimeInterval(1))
                ProgressView(timerInterval: r, countsDown: true) {
                    Text(name.prefix(3))
                } currentValueLabel: {
                    Text(timerInterval: r, countsDown: true, showsHours: false).font(.caption2).monospacedDigit()
                }.progressViewStyle(.circular)
            } else if let b = c.back, let l = b.letter {
                // the next school day's letter
                VStack(spacing: -2) {
                    Text(b.when == "Tomorrow" ? "TMRW" : b.weekday.prefix(3).uppercased()).font(.system(size: 10, weight: .semibold))
                    Text(String(l)).font(.system(size: 24, weight: .bold, design: .rounded)).widgetAccentable()
                }
            } else { Text("MHS") }
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 2) {
                Text(name).font(.headline).widgetAccentable().lineLimit(1)
                if let u = c.until, c.inSession {
                    Text(timerInterval: c.date...max(u, c.date.addingTimeInterval(1)), countsDown: true).font(.title3.monospacedDigit())
                    if let n = c.next { Text(n).font(.caption2).lineLimit(1) }
                } else if c.empty {
                    Text("Getting the school calendar…").font(.caption2)
                } else {
                    if let backLine { Text(backLine).font(.subheadline).lineLimit(1) }
                    if let b = c.back, let first = b.firstName, let time = b.firstTime { Text("\(first) · \(time)").font(.caption2).lineLimit(1) }
                }
            }.frame(maxWidth: .infinity, alignment: .leading)
        case .systemMedium:
            NowMediumView(c: c)
        default:
            NowSmallView(c: c)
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
