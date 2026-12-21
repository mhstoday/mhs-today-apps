import SwiftUI
import MhsCore

/// Simple mode, as on the site and the Android app: the date and day letter, a big clock, the block you're in,
/// a second-by-second countdown and what's next, then the day's bell schedule.
struct SimpleView: View {
    @EnvironmentObject var model: AppModel
    let onHome: () -> Void, onOptions: () -> Void, onAccount: () -> Void

    var body: some View {
        let o = model.snap.options
        let fg = Palette.foreground(o.theme)
        ZStack(alignment: .top) {
            Palette.background(o.theme).ignoresSafeArea()
            ScrollView {
                VStack(spacing: 0) {
                    HStack(spacing: 8) {
                        // back to the rest of the app (Today, My classes…)
                        OutlineButton("‹ MHS Today", fg: fg, action: onHome)
                        Spacer(minLength: 0)
                        OutlineButton("Options", fg: fg, action: onOptions)
                        OutlineButton(model.snap.signedIn ? "Account" : "Sign in", fg: fg, action: onAccount)
                    }
                    // redraws every second
                    TimelineView(.periodic(from: .now, by: 1)) { ctx in content(now: ctx.date) }
                }
                .padding(.horizontal, 20).padding(.vertical, 12)
            }
            .defaultScrollAnchor(debugScrollAnchor)
            .refreshable { await model.refreshAll() }
            StatusBarCover(color: Palette.background(o.theme))
        }
        // "Keep the screen on" holds while this page is showing
        .onAppear { UIApplication.shared.isIdleTimerDisabled = o.keepAwake }
        .onChange(of: o.keepAwake) { _, v in UIApplication.shared.isIdleTimerDisabled = v }
        .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
    }

    @ViewBuilder
    private func content(now: Date) -> some View {
        let o = model.snap.options
        let fg = Palette.foreground(o.theme), accent = Palette.accent(o.accent, theme: o.theme)
        if let st = model.snap.state(now: now), let cal = model.snap.calendar {
            VStack(spacing: 0) {
                Spacer().frame(height: 36)
                if o.date { Text(dateLine(st)).font(.system(size: 20)).foregroundStyle(fg.opacity(0.75)).multilineTextAlignment(.center) }
                clock(st, o, fg)
                HStack(spacing: 10) {
                    if let c = Color.block(st.block) { Circle().fill(c).frame(width: 14, height: 14) }
                    Text(st.title).font(.system(size: 28, weight: .bold)).foregroundStyle(accent).multilineTextAlignment(.center)
                }
                if let left = st.left {
                    VStack(spacing: 0) {
                        Text(o.minutes ? SimpleMode.minutesText(left) : SimpleMode.countdown(left))
                            .font(.system(size: left >= 60 ? 56 : 68, weight: .bold)).monospacedDigit()
                            .minimumScaleFactor(0.5).lineLimit(1).foregroundStyle(fg)
                        Text(st.leftLabel).font(.system(size: 18)).foregroundStyle(fg.opacity(0.8))
                    }.padding(.top, 12)
                }
                if let next = st.next, o.next || !st.day.schoolDay {
                    Text(next).font(.system(size: 18)).foregroundStyle(fg.opacity(0.85)).multilineTextAlignment(.center).padding(.top, 12)
                }
                if o.schedule && !st.schedule.isEmpty {
                    Text("Today · \(st.scheduleName)").font(.system(size: 16, weight: .semibold)).foregroundStyle(fg.opacity(0.8)).padding(.top, 32).padding(.bottom, 8)
                    ScheduleList(rows: st.schedule, mode: SimpleMode(calendar: cal, classes: model.snap.classes, h24: o.h24), fg: fg, accent: accent)
                        .frame(maxWidth: 480)
                }
                StatusLine(snap: model.snap, syncing: model.syncing).foregroundStyle(fg.opacity(0.6)).padding(.top, 28).padding(.bottom, 16)
            }
        } else {
            VStack(spacing: 12) {
                Text("MHS Today").font(.system(size: 32, weight: .bold)).foregroundStyle(accent)
                Text(model.syncing ? "Getting the school calendar…" : "Connect to the internet once to get the school calendar.")
                    .multilineTextAlignment(.center).foregroundStyle(fg)
            }.padding(.top, 80)
        }
    }

    private func dateLine(_ st: SimpleState) -> String { st.now.date.longText + (st.day.dayLetter.map { " · Day \($0)" } ?? "") }

    @ViewBuilder
    private func clock(_ st: SimpleState, _ o: Options, _ fg: Color) -> some View {
        let secs = Int((st.now.minutes * 60).rounded())
        let hhmm = Bell.fromMinutes(Double(secs / 60))
        let parts = o.h24 ? [String(hhmm.hasPrefix("0") ? String(hhmm.dropFirst()) : hhmm), ""] : Bell.formatTime(hhmm).split(separator: " ").map(String.init)
        HStack(alignment: .lastTextBaseline, spacing: 6) {
            Text(o.seconds ? "\(parts[0]):\(String(format: "%02d", secs % 60))" : parts[0])
                .font(.system(size: o.seconds ? 64 : 84, weight: .bold)).monospacedDigit().minimumScaleFactor(0.5).lineLimit(1)
            if parts.count > 1, !parts[1].isEmpty { Text(parts[1]).font(.system(size: 24)).foregroundStyle(fg.opacity(0.8)) }
        }.foregroundStyle(fg)
    }
}

/// Keeps scrolled text from showing through behind the clock and battery at the top of a full-screen page.
struct StatusBarCover: View {
    let color: Color
    var body: some View { Color.clear.frame(height: 0).frame(maxWidth: .infinity).background(color.ignoresSafeArea(edges: .top)) }
}

/// The outlined pill buttons of Simple mode and its pages (Material's OutlinedButton).
struct OutlineButton: View {
    let text: String; let fg: Color; var enabled = true; let action: () -> Void
    init(_ text: String, fg: Color, enabled: Bool = true, action: @escaping () -> Void) { self.text = text; self.fg = fg; self.enabled = enabled; self.action = action }
    var body: some View {
        Button(action: action) {
            Text(text).font(.system(size: 14, weight: .medium)).foregroundStyle(fg.opacity(enabled ? 1 : 0.4)).lineLimit(1)
                .padding(.horizontal, 16).frame(height: 40)
                .overlay(Capsule().stroke(fg.opacity(0.5), lineWidth: 1)).contentShape(Capsule())
        }.buttonStyle(.plain).disabled(!enabled)
    }
}

struct ScheduleList: View {
    let rows: [ScheduleRow]
    let mode: SimpleMode
    let fg: Color, accent: Color

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                let alpha = row.done && !row.now ? 0.45 : 1.0
                HStack(alignment: .center, spacing: 0) {
                    Circle().fill(Color.block(row.block) ?? .clear).frame(width: 12, height: 12).opacity(alpha).frame(width: 22, alignment: .leading)
                    Text("\(mode.fmtTime(row.start)) – \(mode.fmtTime(row.end))").font(.system(size: 14)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.8)
                        .foregroundStyle((row.now ? accent : fg).opacity(0.8 * alpha)).frame(width: 150, alignment: .leading)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(row.name).font(.system(size: 16, weight: row.now ? .bold : .regular)).foregroundStyle((row.now ? accent : fg).opacity(alpha))
                        if let n = row.note { Text(n).font(.system(size: 13)).foregroundStyle(fg.opacity(0.6 * alpha)) }
                    }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 12).padding(.vertical, 8)
                .background(row.now ? accent.opacity(0.18) : .clear, in: RoundedRectangle(cornerRadius: 12))
            }
        }
    }
}

struct StatusLine: View {
    let snap: Snapshot
    let syncing: Bool
    var body: some View {
        Text(text).font(.system(size: 13)).multilineTextAlignment(.center)
    }
    private var text: String {
        if syncing { return "Updating…" }
        if snap.offline, let t = snap.lastSync { return "Offline · saved \(ago(t))" }
        if snap.offline { return "Offline" }
        if snap.signInEnded { return "Your session ended · sign in again for your classes" }
        if snap.signedIn && snap.classes.isEmpty { return "Signed in · add your classes on mhstoday.com" }
        if snap.signedIn { return "Your classes · only you see them" }
        return "School bell schedule · sign in for your classes"
    }
}
