import SwiftUI
import ActivityKit
import MhsCore

/// Options (including the optional class timer) and the account.
struct SettingsView: View {
    @EnvironmentObject var model: AppModel
    @State private var showSignIn = false

    var body: some View {
        let o = model.snap.options
        let bind = { (kp: WritableKeyPath<Options, Bool>) in
            Binding(get: { model.snap.options[keyPath: kp] }, set: { v in var n = model.snap.options; n[keyPath: kp] = v; model.setOptions(n) })
        }
        NavigationStack {
            Form {
                Section {
                    Toggle("Show class and time left", isOn: bind(\.classTimer))
                    if o.classTimer && !ActivityAuthorizationInfo().areActivitiesEnabled {
                        Text("Live Activities are off for MHS Today. Turn them on in Settings › MHS Today.").font(.footnote).foregroundStyle(.orange)
                    }
                } header: { Text("Class timer") } footer: {
                    Text("While it's on, a Live Activity on your lock screen and Dynamic Island (and on a paired Apple Watch) names your class and counts down to the bell. It is off until you turn it on.")
                }
                Section("Show") {
                    Toggle("What's next", isOn: bind(\.next))
                    Toggle("Today's schedule", isOn: bind(\.schedule))
                    Toggle("Date and day letter", isOn: bind(\.date))
                    Toggle("Seconds on the clock", isOn: bind(\.seconds))
                    Toggle("24-hour clock", isOn: bind(\.h24))
                    Toggle("Time left in minutes only", isOn: bind(\.minutes))
                    Toggle("Keep the screen on", isOn: bind(\.keepAwake))
                }
                Section("Look") {
                    Picker("Background", selection: Binding(get: { o.theme }, set: { v in var n = o; n.theme = v; model.setOptions(n) })) {
                        Text("Black").tag("black"); Text("Dark blue").tag("dark"); Text("Light").tag("light")
                    }
                    Picker("Color", selection: Binding(get: { o.accent }, set: { v in var n = o; n.accent = v; model.setOptions(n) })) {
                        ForEach(["gold", "blue", "green", "pink", "plain"], id: \.self) { Text($0.capitalized).tag($0) }
                    }
                }
                Section("Account") {
                    if model.snap.signedIn {
                        LabeledContent("Signed in as", value: model.snap.userName ?? "your account")
                        Button("Sign out", role: .destructive) { Task { await model.signOut() } }
                    } else {
                        Button("Sign in") { showSignIn = true }
                    }
                }
                Section("About") {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")
                    Link("mhstoday.com", destination: URL(string: "https://mhstoday.com")!)
                }
            }
            .navigationTitle("Settings")
            .sheet(isPresented: $showSignIn) { SignInView() }
        }
    }
}
