import SwiftUI
import MhsCore

/// Today (and the next school days): the day letter, the bell schedule with your classes, lunch and the rotation.
struct TodayView: View {
    @EnvironmentObject var model: AppModel
    @State private var offset = 0 // school days from today

    var body: some View {
        NavigationStack {
            Group {
                if let cal = model.snap.calendar {
                    let mode = SimpleMode(calendar: cal, classes: model.snap.classes, h24: model.snap.options.h24)
                    let today = SimpleMode.schoolNow(tz: cal.tz, offsetMs: model.snap.offsetMs)
                    let date = shifted(cal, today.date, offset)
                    let day = cal.dayInfo(date)
                    let now = date == today.date ? today : SchoolNow(date: date, minutes: -1)
                    let rows = mode.schedule(day, now, date == today.date ? mode.state(today).current : nil)
                    List {
                        Section {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(date.longText).font(.headline)
                                Text(day.schoolDay ? "Day \(day.dayLetter.map(String.init) ?? "?")" : (day.reason == "weekend" ? "Weekend" : "No school" + (day.label.isEmpty ? "" : " – \(day.label)")))
                                    .foregroundStyle(.secondary)
                            }
                        }
                        if !rows.isEmpty {
                            Section("Schedule") {
                                ForEach(Array(rows.enumerated()), id: \.offset) { _, r in
                                    HStack {
                                        Circle().fill(Color.block(r.block) ?? .clear).frame(width: 10, height: 10)
                                        VStack(alignment: .leading) {
                                            Text(r.name).fontWeight(r.now ? .bold : .regular)
                                            Text("\(mode.fmtTime(r.start)) – \(mode.fmtTime(r.end))").font(.footnote).foregroundStyle(.secondary)
                                        }
                                        Spacer()
                                        if r.now { Text("Now").font(.caption.bold()).foregroundStyle(.tint) }
                                    }
                                    .opacity(r.done && !r.now ? 0.5 : 1)
                                }
                            }
                        }
                    }
                } else {
                    ContentUnavailableView("No calendar yet", systemImage: "calendar", description: Text("Connect once to save the school calendar."))
                }
            }
            .navigationTitle("Today")
            .toolbar {
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button { offset -= 1 } label: { Image(systemName: "chevron.left") }.accessibilityLabel("Previous school day")
                    Button("Today") { offset = 0 }.disabled(offset == 0)
                    Button { offset += 1 } label: { Image(systemName: "chevron.right") }.accessibilityLabel("Next school day")
                }
            }
            .refreshable { await model.refreshAll() }
        }
    }

    /// `n` school days from `d` (negative: back); a day off today stays put at 0.
    private func shifted(_ cal: SchoolCalendar, _ d: CalDate, _ n: Int) -> CalDate {
        var out = d
        for _ in 0..<abs(n) { out = cal.nextSchoolDay(out, step: n < 0 ? -1 : 1) ?? out }
        return out
    }
}
