import SwiftUI
import ActivityKit
import MhsCore

/// A settings-style page in Simple mode's colors: a Back button and a title over a scrolling column (the Android
/// app's Page).
struct SimplePage<Content: View>: View {
    let title: String
    let theme: String
    let onBack: () -> Void
    @ViewBuilder var content: Content

    var body: some View {
        let fg = Palette.foreground(theme)
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Button(action: onBack) {
                    Text("‹ Back").font(.system(size: 14, weight: .medium)).foregroundStyle(fg).padding(.horizontal, 12).frame(height: 40).contentShape(Rectangle())
                }.buttonStyle(.plain)
                Text(title).font(.system(size: 28, weight: .bold)).foregroundStyle(fg).padding(.vertical, 8)
                VStack(alignment: .leading, spacing: 0) { content }.frame(maxWidth: .infinity, alignment: .leading)
            }
            // on an iPad the page sits in the middle, not at the left edge
            .frame(maxWidth: 560, alignment: .leading).padding(.horizontal, 20).padding(.vertical, 12).frame(maxWidth: .infinity)
        }
        .defaultScrollAnchor(debugScrollAnchor)
        .overlay(alignment: .top) { StatusBarCover(color: Palette.background(theme)) }
        .background(Palette.background(theme).ignoresSafeArea())
    }
}

/// Simple mode's options, as on the site and the Android app, and the class timer.
struct OptionsView: View {
    @EnvironmentObject var model: AppModel
    let onBack: () -> Void

    private static let accents = [("gold", "Gold"), ("blue", "Blue"), ("green", "Green"), ("pink", "Pink"), ("plain", "Plain")]
    private static let themes = [("black", "Black"), ("dark", "Dark blue"), ("light", "Light")]

    var body: some View {
        let o = model.snap.options
        let theme = o.theme
        let fg = Palette.foreground(theme), accent = Palette.accent(o.accent, theme: theme)
        SimplePage(title: "Options", theme: theme, onBack: onBack) {
            heading("Show", fg)
            toggle("What's next", \.next, fg, accent)
            toggle("Today's schedule", \.schedule, fg, accent)
            toggle("Date and day letter", \.date, fg, accent)
            toggle("Seconds on the clock", \.seconds, fg, accent)
            toggle("24-hour clock", \.h24, fg, accent)
            toggle("Time left in minutes only", \.minutes, fg, accent)
            toggle("Keep the screen on", \.keepAwake, fg, accent)

            heading("Class timer", fg)
            toggle("Show class and time left", \.classTimer, fg, accent)
            if o.classTimer && !ActivityAuthorizationInfo().areActivitiesEnabled {
                Text("Live Activities are off for MHS Today. Turn them on in Settings › MHS Today.").font(.system(size: 14)).foregroundStyle(accent).padding(.bottom, 4)
            }
            if o.classTimer && ActivityAuthorizationInfo().areActivitiesEnabled {
                // a Live Activity only exists during a school day, and iOS only lets an open app start one
                let live = model.snap.timeline()?.entries.first?.moment(now: Date()) != nil
                Text(live ? "On now: look at your lock screen or the Dynamic Island."
                          : "Nothing to count down right now. Open MHS Today once during the school day and the timer starts, then follows the bells.")
                    .font(.system(size: 14)).foregroundStyle(accent).padding(.bottom, 4).fixedSize(horizontal: false, vertical: true)
            }
            Text("While it's on, a Live Activity on your lock screen and Dynamic Island (and on a paired Apple Watch) names your class and counts down to the bell. It is off until you turn it on.")
                .font(.system(size: 14)).foregroundStyle(fg.opacity(0.7)).fixedSize(horizontal: false, vertical: true)

            heading("Look", fg)
            choice("Background", OptionsView.themes, o.theme, fg, accent, theme) { v in var n = o; n.theme = v; model.setOptions(n) }
            choice("Color", OptionsView.accents, o.accent, fg, accent, theme) { v in var n = o; n.accent = v; model.setOptions(n) }
            Text("The Today and My classes pages follow the phone's light or dark mode; these colors are Simple mode's and the widgets'.")
                .font(.system(size: 14)).foregroundStyle(fg.opacity(0.7)).fixedSize(horizontal: false, vertical: true).padding(.top, 10)
            OutlineButton("Reset", fg: fg) { model.setOptions(Options()) }.padding(.top, 16)
        }
    }

    private func heading(_ text: String, _ fg: Color) -> some View {
        Text(text).font(.system(size: 14, weight: .semibold)).foregroundStyle(fg.opacity(0.7)).padding(.top, 20).padding(.bottom, 4)
    }

    private func toggle(_ label: String, _ kp: WritableKeyPath<Options, Bool>, _ fg: Color, _ accent: Color) -> some View {
        Toggle(isOn: Binding(get: { model.snap.options[keyPath: kp] }, set: { v in var n = model.snap.options; n[keyPath: kp] = v; model.setOptions(n) })) {
            Text(label).font(.system(size: 17)).foregroundStyle(fg)
        }.tint(accent).padding(.vertical, 6)
    }

    private func choice(_ label: String, _ values: [(String, String)], _ selected: String, _ fg: Color, _ accent: Color, _ theme: String,
                        pick: @escaping (String) -> Void) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(.system(size: 17)).foregroundStyle(fg).padding(.top, 10)
            FlowRow {
                ForEach(values, id: \.0) { value, name in
                    let on = value == selected
                    Button { pick(value) } label: {
                        HStack(spacing: 6) {
                            if on { Image(systemName: "checkmark").font(.system(size: 12, weight: .bold)) }
                            Text(name).font(.system(size: 14, weight: .medium))
                        }
                        .foregroundStyle(fg).padding(.horizontal, 14).frame(height: 34)
                        .background(on ? accent.opacity(theme == "light" ? 0.18 : 0.22) : .clear, in: RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).stroke(fg.opacity(on ? 0 : 0.5), lineWidth: 1))
                        .contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityAddTraits(on ? .isSelected : [])
                }
            }
        }
    }
}
