import SwiftUI
import MhsCore

/// Simple mode's colors for a widget.
struct WidgetStyle {
    let bg: Color, fg: Color, accent: Color, dim: Color, faint: Color
    init(_ o: Options) {
        bg = Palette.background(o.theme); fg = Palette.foreground(o.theme)
        accent = Palette.accent(o.accent, theme: o.theme)
        dim = fg.opacity(0.68); faint = fg.opacity(0.12)
    }
}

private struct WidgetCountdown: View {
    let c: WidgetContent
    var body: some View {
        if let u = c.until { Text(timerInterval: c.date...max(u, c.date.addingTimeInterval(1)), countsDown: true) }
    }
}

private struct WidgetProgress: View {
    let c: WidgetContent
    var body: some View {
        if let from = c.progressFrom, let u = c.until, from < u {
            ProgressView(timerInterval: from...u, countsDown: false) { EmptyView() } currentValueLabel: { EmptyView() }
                .tint(WidgetStyle(c.options).accent)
        }
    }
}

/// Nothing saved yet: the widget is fetching the public calendar itself.
private struct WaitingView: View {
    let c: WidgetContent
    var body: some View {
        let s = WidgetStyle(c.options)
        VStack(alignment: .leading, spacing: 4) {
            Text("MHS Today").font(.headline).foregroundStyle(s.accent)
            Text("Getting the school calendar…").font(.footnote).foregroundStyle(s.dim)
            Spacer(minLength: 0)
        }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

/// The block you're in with its countdown; or, with no more school today, when school is back and what's first.
/// The small widget, and the left half of the medium one.
struct NowBlock: View {
    let c: WidgetContent
    var big: CGFloat = 36

    var body: some View {
        let s = WidgetStyle(c.options)
        VStack(alignment: .leading, spacing: 3) {
            if c.inSession {
                Text([c.dateLine, c.dayText].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption).foregroundStyle(s.dim).lineLimit(1).minimumScaleFactor(0.8)
                HStack(spacing: 6) {
                    if let col = c.blockColor { Circle().fill(Color(hex: col)).frame(width: 10, height: 10) }
                    Text(c.short).font(.headline).foregroundStyle(s.accent).lineLimit(1).minimumScaleFactor(0.75)
                }
                WidgetCountdown(c: c).font(.system(size: big, weight: .bold, design: .rounded)).monospacedDigit()
                    .foregroundStyle(s.fg).minimumScaleFactor(0.6).lineLimit(1)
                if c.progressFrom != nil { WidgetProgress(c: c) }
                else { Text(c.leftLabel).font(.caption).foregroundStyle(s.dim).lineLimit(1) }
                Spacer(minLength: 0)
                if let n = c.next, c.options.next { Text(n).font(.caption).foregroundStyle(s.fg.opacity(0.9)).lineLimit(2).minimumScaleFactor(0.85) }
            } else {
                Text(c.offTitle.uppercased()).font(.caption.weight(.heavy)).foregroundStyle(s.accent).lineLimit(1)
                if !c.offDetail.isEmpty { Text(c.offDetail).font(.caption).foregroundStyle(s.dim).lineLimit(1).minimumScaleFactor(0.8) }
                if let b = c.back {
                    Text("School's back").font(.caption).foregroundStyle(s.dim).padding(.top, 2)
                    Text(b.when).font(.system(size: 26, weight: .bold, design: .rounded)).foregroundStyle(s.fg).lineLimit(1).minimumScaleFactor(0.6)
                    Text([b.letter.map { "Day \($0)" } ?? "", b.scheduleName].filter { !$0.isEmpty }.joined(separator: " · "))
                        .font(.subheadline.weight(.semibold)).foregroundStyle(s.accent).lineLimit(1).minimumScaleFactor(0.75)
                    Spacer(minLength: 0)
                    if let name = b.firstName, let time = b.firstTime {
                        HStack(spacing: 5) {
                            if let col = b.firstColor { Circle().fill(Color(hex: col)).frame(width: 8, height: 8) }
                            Text(name).font(.caption.weight(.semibold)).foregroundStyle(s.fg).lineLimit(1)
                        }
                        Text(b.daysAway > 1 ? "\(time) · in \(b.daysAway) days" : "starts \(time)").font(.caption).foregroundStyle(s.dim).lineLimit(1).minimumScaleFactor(0.8)
                    }
                } else {
                    Text("No more school days on the calendar").font(.footnote).foregroundStyle(s.dim)
                    Spacer(minLength: 0)
                }
            }
        }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

/// One block: its color, when it starts, its name. `roomy` is the large widget's taller line.
struct WidgetRowLine: View {
    let row: WidgetRow
    let s: WidgetStyle
    var roomy = false
    var shortTime = true

    var body: some View {
        HStack(spacing: roomy ? 10 : 6) {
            RoundedRectangle(cornerRadius: 2).fill(row.color.map { Color(hex: $0) } ?? s.fg.opacity(0.3))
                .frame(width: roomy ? 4 : 3, height: roomy ? 20 : 13)
            Text(shortTime ? row.shortTime : row.time).font(roomy ? .subheadline : .caption2).monospacedDigit()
                .foregroundStyle(s.dim).frame(width: roomy ? 74 : (shortTime ? 34 : 54), alignment: .leading).lineLimit(1).minimumScaleFactor(0.8)
            Text(row.name).font((roomy ? Font.subheadline : .caption).weight(row.now ? .bold : .regular))
                .foregroundStyle(row.now ? s.accent : s.fg).lineLimit(1).minimumScaleFactor(0.8)
            Spacer(minLength: 0)
            if roomy { Text(row.now ? "until \(row.end)" : row.end).font(.caption).monospacedDigit().foregroundStyle(row.now ? s.accent : s.dim.opacity(0.7)).lineLimit(1) }
        }
        .padding(.horizontal, roomy ? 8 : 0)
        .frame(maxHeight: roomy ? .infinity : nil)
        .background { if roomy && row.now { RoundedRectangle(cornerRadius: 8).fill(s.accent.opacity(0.16)) } }
        .opacity(row.done ? 0.45 : 1)
    }
}

/// The medium "now" widget: the countdown on the left, the next blocks on the right.
struct NowMediumView: View {
    let c: WidgetContent
    var body: some View {
        if c.empty { WaitingView(c: c) } else {
            let s = WidgetStyle(c.options)
            HStack(spacing: 12) {
                NowBlock(c: c).frame(maxWidth: .infinity)
                Rectangle().fill(s.faint).frame(width: 1)
                VStack(alignment: .leading, spacing: 5) {
                    Text(c.inSession ? "Today\(c.scheduleName.isEmpty ? "" : " · \(c.scheduleName)")" : (c.back.map { "\($0.weekday)'s classes" } ?? "MHS Today"))
                        .font(.caption2.weight(.bold)).foregroundStyle(s.dim).lineLimit(1)
                    ForEach(c.window(5, compact: true)) { WidgetRowLine(row: $0, s: s) }
                    Spacer(minLength: 0)
                }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            }
        }
    }
}

struct NowSmallView: View {
    let c: WidgetContent
    var body: some View { if c.empty { WaitingView(c: c) } else { NowBlock(c: c) } }
}

/// The top line of the schedule widgets: which day this is, and the countdown when school is on.
private struct ScheduleHeader: View {
    let c: WidgetContent
    let large: Bool
    var body: some View {
        let s = WidgetStyle(c.options)
        HStack(alignment: .top) {
            VStack(alignment: .leading, spacing: 1) {
                if c.inSession {
                    if large { Text(c.dateLine).font(.caption).foregroundStyle(s.dim) }
                    Text([large ? "" : c.dateLine, c.dayText, c.scheduleName].filter { !$0.isEmpty }.joined(separator: " · "))
                        .font(large ? .title3.weight(.bold) : .caption.weight(.bold)).foregroundStyle(s.accent).lineLimit(1).minimumScaleFactor(0.7)
                } else {
                    let off = [c.offTitle, c.offDetail].filter { !$0.isEmpty }.joined(separator: " · ")
                    if large { Text(off).font(.caption).foregroundStyle(s.dim).lineLimit(1) }
                    if let b = c.back {
                        Text([b.when, b.letter.map { "Day \($0)" } ?? "", large ? "" : b.scheduleName].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(large ? .title3.weight(.bold) : .caption.weight(.bold)).foregroundStyle(s.accent).lineLimit(1).minimumScaleFactor(0.7)
                        if large {
                            Text([b.scheduleName.isEmpty ? "" : "\(b.scheduleName) schedule", b.firstTime.map { "first bell \($0)" } ?? ""]
                                .filter { !$0.isEmpty }.joined(separator: " · ")).font(.caption).foregroundStyle(s.dim).lineLimit(1)
                        }
                    } else {
                        Text(off).font(large ? .title3.weight(.bold) : .caption.weight(.bold)).foregroundStyle(s.accent).lineLimit(1)
                    }
                }
            }
            Spacer(minLength: 6)
            if c.inSession {
                if large {
                    VStack(alignment: .trailing, spacing: 0) {
                        WidgetCountdown(c: c).font(.system(size: 30, weight: .bold, design: .rounded)).monospacedDigit().foregroundStyle(s.fg)
                            .multilineTextAlignment(.trailing).lineLimit(1)
                        Text(c.leftLabel == "left" ? "left in \(c.short)" : c.leftLabel).font(.caption).foregroundStyle(s.dim).lineLimit(1)
                    }.frame(maxWidth: 170, alignment: .trailing)
                } else {
                    WidgetCountdown(c: c).font(.caption.weight(.bold)).monospacedDigit().foregroundStyle(s.fg)
                        .multilineTextAlignment(.trailing).frame(maxWidth: 70, alignment: .trailing).lineLimit(1)
                }
            } else if !large, c.back != nil {
                Text(c.offTitle).font(.caption).foregroundStyle(s.dim).lineLimit(1)
            }
        }
    }
}

/// The medium schedule widget: the whole day in two columns (or the next school day's, when there's no more today).
struct ScheduleMediumView: View {
    let c: WidgetContent
    var body: some View {
        if c.empty { WaitingView(c: c) } else {
            let s = WidgetStyle(c.options)
            let rows = c.window(10, compact: true)
            let half = rows.count > 5 ? (rows.count + 1) / 2 : rows.count
            VStack(alignment: .leading, spacing: 6) {
                ScheduleHeader(c: c, large: false)
                if rows.isEmpty { Text("No more school days on the calendar").font(.footnote).foregroundStyle(s.dim) }
                HStack(alignment: .top, spacing: 12) {
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(rows.prefix(half)) { WidgetRowLine(row: $0, s: s, shortTime: rows.count > 5).frame(maxHeight: 26) }
                        Spacer(minLength: 0)
                    }.frame(maxWidth: .infinity, alignment: .leading)
                    if rows.count > half {
                        VStack(alignment: .leading, spacing: 0) {
                            ForEach(rows.dropFirst(half)) { WidgetRowLine(row: $0, s: s).frame(maxHeight: 26) }
                            Spacer(minLength: 0)
                        }.frame(maxWidth: .infinity, alignment: .leading)
                    }
                }.frame(maxHeight: .infinity)
            }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
    }
}

/// The large schedule widget: the countdown on top, then every block of the day with its times.
struct ScheduleLargeView: View {
    let c: WidgetContent
    var body: some View {
        if c.empty { WaitingView(c: c) } else {
            let s = WidgetStyle(c.options)
            let rows = c.window(11, compact: false)
            VStack(alignment: .leading, spacing: 8) {
                ScheduleHeader(c: c, large: true)
                if c.inSession && c.progressFrom != nil { WidgetProgress(c: c) }
                else { Rectangle().fill(s.faint).frame(height: 1) }
                if rows.isEmpty {
                    Text("No more school days on the calendar").font(.footnote).foregroundStyle(s.dim)
                    Spacer(minLength: 0)
                } else {
                    VStack(spacing: 2) { ForEach(rows) { WidgetRowLine(row: $0, s: s, roomy: true, shortTime: false).frame(maxHeight: 34) } }
                    Spacer(minLength: 0)
                    if let n = c.next, c.inSession { Text(n).font(.caption).foregroundStyle(s.dim).lineLimit(1) }
                }
            }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
    }
}

/// The week ahead: each weekday's letter (A–D), days off and unusual schedules.
struct WeekMediumView: View {
    let c: WidgetContent
    var body: some View {
        if c.empty { WaitingView(c: c) } else {
            let s = WidgetStyle(c.options)
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("Week ahead").font(.caption.weight(.bold)).foregroundStyle(s.accent)
                    Spacer()
                    Text(c.inSession ? [c.dayText, c.scheduleName].filter { !$0.isEmpty }.joined(separator: " · ") : c.offTitle)
                        .font(.caption).foregroundStyle(s.dim).lineLimit(1)
                }
                Spacer(minLength: 0)
                HStack(alignment: .top, spacing: 4) {
                    ForEach(c.week) { d in
                        VStack(spacing: 3) {
                            Text(d.weekday.uppercased()).font(.caption2.weight(.bold)).foregroundStyle(d.today ? s.accent : s.dim)
                            ZStack {
                                Circle().fill(d.today && d.letter != nil ? s.accent : s.faint)
                                Text(d.letter.map { String($0) } ?? "–").font(.system(size: 22, weight: .bold, design: .rounded))
                                    .foregroundStyle(d.today && d.letter != nil ? s.bg : (d.letter == nil ? s.dim : s.fg))
                            }.frame(width: 44, height: 44)
                            Text("\(d.dayNumber)").font(.caption.weight(.semibold)).foregroundStyle(s.fg)
                            Text(d.label).font(.system(size: 9)).foregroundStyle(s.dim).lineLimit(2).multilineTextAlignment(.center).minimumScaleFactor(0.8)
                        }.frame(maxWidth: .infinity)
                    }
                }
                Spacer(minLength: 0)
            }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
    }
}

struct WeekSmallView: View {
    let c: WidgetContent
    var body: some View {
        if c.empty { WaitingView(c: c) } else {
            let s = WidgetStyle(c.options)
            VStack(alignment: .leading, spacing: 0) {
                Text("Week ahead").font(.caption.weight(.bold)).foregroundStyle(s.accent).padding(.bottom, 4)
                ForEach(c.week) { d in
                    HStack(spacing: 6) {
                        Text(d.weekday).font(.caption.weight(d.today ? .bold : .regular)).foregroundStyle(d.today ? s.accent : s.fg).frame(width: 30, alignment: .leading)
                        Text("\(d.dayNumber)").font(.caption).monospacedDigit().foregroundStyle(s.dim).frame(width: 18, alignment: .trailing)
                        if let l = d.letter {
                            Text("Day \(String(l))").font(.caption.weight(.bold)).foregroundStyle(s.fg)
                            if !d.label.isEmpty { Circle().fill(s.accent).frame(width: 5, height: 5) }
                        } else {
                            Text(d.label).font(.caption).foregroundStyle(s.dim).lineLimit(1).minimumScaleFactor(0.7)
                        }
                        Spacer(minLength: 0)
                    }.frame(maxHeight: .infinity)
                }
            }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
    }
}
