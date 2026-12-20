import SwiftUI
import MhsCore

/// Simple mode: the date and day letter, a big clock, the block you're in, a countdown and what's next.
struct SimpleView: View {
    @EnvironmentObject var model: AppModel

    var body: some View {
        let o = model.snap.options
        ZStack {
            Palette.background(o.theme).ignoresSafeArea()
            // redraws every second (every minute when seconds are hidden)
            TimelineView(.periodic(from: .now, by: o.seconds || !o.minutes ? 1 : 15)) { ctx in
                content(now: ctx.date)
            }
        }
        .preferredColorScheme(o.theme == "light" ? .light : .dark)
        // "Keep the screen on" holds while this page is showing
        .onAppear { UIApplication.shared.isIdleTimerDisabled = o.keepAwake }
        .onChange(of: o.keepAwake) { _, v in UIApplication.shared.isIdleTimerDisabled = v }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
    }

    @ViewBuilder
    private func content(now: Date) -> some View {
        let o = model.snap.options
        let fg = Palette.foreground(o.theme), accent = Palette.accent(o.accent, theme: o.theme)
        if let st = model.snap.state(now: now) {
            ScrollView {
                VStack(spacing: 14) {
                    if o.date { Text(dateLine(st)).font(.title3).foregroundStyle(fg.opacity(0.75)) }
                    clock(st, o, fg)
                    HStack(spacing: 10) {
                        if let c = Color.block(st.block) { Circle().fill(c).frame(width: 14, height: 14) }
                        Text(st.title).font(.title.bold()).foregroundStyle(accent).multilineTextAlignment(.center)
                    }
                    if let left = st.left {
                        VStack(spacing: 2) {
                            Text(o.minutes ? SimpleMode.minutesText(left) : SimpleMode.countdown(left))
                                .font(.system(size: left >= 60 ? 56 : 68, weight: .bold, design: .rounded)).monospacedDigit()
                                .minimumScaleFactor(0.5).lineLimit(1).foregroundStyle(fg)
                            Text(st.leftLabel).foregroundStyle(fg.opacity(0.8))
                        }
                    }
                    if let next = st.next, o.next || !st.day.schoolDay {
                        Text(next).foregroundStyle(fg.opacity(0.85)).multilineTextAlignment(.center)
                    }
                    if o.schedule && !st.schedule.isEmpty {
                        Text("Today · \(st.scheduleName)").font(.headline).foregroundStyle(fg.opacity(0.8)).padding(.top, 24)
                        ScheduleList(rows: st.schedule, mode: SimpleMode(calendar: model.snap.calendar!, classes: model.snap.classes, h24: o.h24),
                                     fg: fg, accent: accent)
                    }
                    StatusLine(snap: model.snap, syncing: model.syncing).foregroundStyle(fg.opacity(0.6)).padding(.top, 20)
                }
                .padding()
            }
            .refreshable { await model.refreshAll() }
        } else {
            VStack(spacing: 12) {
                ProgressView()
                Text(model.snap.offline ? "Can't reach mhstoday.com. Connect once to save the school calendar." : "Loading the school calendar…")
                    .multilineTextAlignment(.center).padding()
            }.foregroundStyle(fg)
        }
    }

    private func dateLine(_ st: SimpleState) -> String { st.now.date.longText + (st.day.dayLetter.map { " · Day \($0)" } ?? "") }

    @ViewBuilder
    private func clock(_ st: SimpleState, _ o: Options, _ fg: Color) -> some View {
        let secs = Int((st.now.minutes * 60).rounded())
        let hhmm = Bell.fromMinutes(Double(secs / 60))
        let parts = o.h24 ? [String(hhmm.hasPrefix("0") ? String(hhmm.dropFirst()) : hhmm), ""] : Bell.formatTime(hhmm).split(separator: " ").map(String.init)
        HStack(alignment: .lastTextBaseline, spacing: 4) {
            Text(o.seconds ? "\(parts[0]):\(String(format: "%02d", secs % 60))" : parts[0])
                .font(.system(size: o.seconds ? 64 : 84, weight: .bold, design: .rounded)).monospacedDigit().minimumScaleFactor(0.5).lineLimit(1)
            if parts.count > 1, !parts[1].isEmpty { Text(parts[1]).font(.title2).foregroundStyle(fg.opacity(0.8)) }
        }.foregroundStyle(fg)
    }
}

struct ScheduleList: View {
    let rows: [ScheduleRow]
    let mode: SimpleMode
    let fg: Color, accent: Color

    var body: some View {
        VStack(spacing: 4) {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                let alpha = row.done && !row.now ? 0.45 : 1.0
                HStack(alignment: .top, spacing: 8) {
                    Circle().fill(Color.block(row.block) ?? .clear).frame(width: 12, height: 12).opacity(alpha).padding(.top, 5)
                    Text("\(mode.fmtTime(row.start)) – \(mode.fmtTime(row.end))").font(.footnote).monospacedDigit()
                        .foregroundStyle((row.now ? accent : fg).opacity(0.8 * alpha)).frame(width: 150, alignment: .leading)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(row.name).font(.body).fontWeight(row.now ? .bold : .regular).foregroundStyle((row.now ? accent : fg).opacity(alpha))
                        if let n = row.note { Text(n).font(.footnote).foregroundStyle(fg.opacity(0.6 * alpha)) }
                    }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 10).padding(.vertical, 7)
                .background(row.now ? accent.opacity(0.18) : .clear, in: RoundedRectangle(cornerRadius: 12))
            }
        }
    }
}

struct StatusLine: View {
    let snap: Snapshot
    let syncing: Bool
    var body: some View {
        Text(text).font(.footnote).multilineTextAlignment(.center)
    }
    private var text: String {
        if syncing { return "Updating…" }
        if snap.offline, let t = snap.lastSync { return "Offline · saved \(t.formatted(.relative(presentation: .named)))" }
        if snap.offline { return "Offline" }
        if snap.signInEnded { return "Your session ended · sign in again for your classes" }
        if snap.signedIn && snap.classes.isEmpty { return "Signed in · add your classes on mhstoday.com" }
        if snap.signedIn { return "Your classes · only you see them" }
        return "School bell schedule · sign in for your classes"
    }
}
