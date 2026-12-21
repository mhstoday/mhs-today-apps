import SwiftUI
import MhsCore

/// Sign in, sign out and update. MHS Today signs in with Google only, and Google won't sign in inside an app, so
/// the app borrows a session from a browser where you're signed in (the Android app's "copy and paste" way): sign
/// in at mhstoday.com in a Private window on a computer, copy the `__Host-mhs_sid` cookie, close the window
/// without signing out, and paste it here. The watch is signed in too.
struct AccountView: View {
    @EnvironmentObject var model: AppModel
    let onBack: () -> Void
    @State private var session = ""
    @State private var message: String?
    @State private var busy = false

    var body: some View {
        let snap = model.snap
        let theme = snap.options.theme
        let fg = Palette.foreground(theme), accent = Palette.accent(snap.options.accent, theme: theme)
        SimplePage(title: snap.signedIn ? "Account" : "Sign in", theme: theme, onBack: onBack) {
            if let m = message ?? model.signInMessage {
                Text(m).font(.system(size: 16)).foregroundStyle(accent).padding(.bottom, 12).fixedSize(horizontal: false, vertical: true)
            }
            if snap.signedIn {
                Text("Signed in as \(snap.userName ?? "you")").font(.system(size: 18)).foregroundStyle(fg)
                Text(snap.classes.isEmpty ? "No classes yet: add them on mhstoday.com (Profile → My classes)." : "Showing your \(snap.classes.count) classes and lunch. Only you see them.")
                    .font(.system(size: 15)).foregroundStyle(fg.opacity(0.75)).padding(.top, 4).fixedSize(horizontal: false, vertical: true)
            } else {
                if snap.signInEnded { Text("Your session ended. Sign in again to see your classes.").font(.system(size: 16)).foregroundStyle(fg).padding(.bottom, 8) }
                Text("Copy and paste").font(.system(size: 16, weight: .semibold)).foregroundStyle(fg)
                ForEach(AccountView.steps, id: \.self) { s in
                    Text(s).font(.system(size: 15)).foregroundStyle(fg.opacity(0.85)).padding(.vertical, 2).fixedSize(horizontal: false, vertical: true)
                }
                SecureField("", text: $session, prompt: Text("Session").foregroundStyle(fg.opacity(0.5)))
                    .textInputAutocapitalization(.never).autocorrectionDisabled().foregroundStyle(fg)
                    .padding(.horizontal, 14).frame(height: 52)
                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(fg.opacity(0.5), lineWidth: 1)).padding(.top, 12)
                FlowRow {
                    Button { link(session) } label: {
                        Text("Sign in").font(.system(size: 14, weight: .medium)).foregroundStyle(theme == "light" ? .white : .black)
                            .padding(.horizontal, 20).frame(height: 40).background(accent.opacity(busy || session.isEmpty ? 0.4 : 1), in: Capsule())
                    }.buttonStyle(.plain).disabled(busy || session.isEmpty)
                    OutlineButton("Paste and sign in", fg: fg, enabled: !busy) {
                        if let s = UIPasteboard.general.string, !s.isEmpty { link(s) } else { message = "Nothing to paste: copy the session first." }
                    }
                }.padding(.top, 8)
                Text("Use a fresh sign-in for each device: signing out on one device ends that session everywhere it's used.")
                    .font(.system(size: 13)).foregroundStyle(fg.opacity(0.6)).padding(.top, 8).fixedSize(horizontal: false, vertical: true)
            }
            Rectangle().fill(fg.opacity(0.2)).frame(height: 1).padding(.vertical, 20)
            OutlineButton(model.syncing ? "Updating…" : "Update now", fg: fg, enabled: !busy && !model.syncing) {
                Task { await model.refreshAll(); message = model.snap.offline ? "Can't reach mhstoday.com: using the saved copy" : "Up to date" }
            }
            if let t = snap.lastSync { Text("Saved \(ago(t))").font(.system(size: 13)).foregroundStyle(fg.opacity(0.6)).padding(.top, 4) }
            if snap.signedIn {
                OutlineButton("Sign out", fg: fg, enabled: !busy) {
                    busy = true
                    Task { await model.signOut(); message = "Signed out"; busy = false }
                }.padding(.top, 12)
                Text("Signing out here signs your watch out too, and ends the session on mhstoday.com.")
                    .font(.system(size: 13)).foregroundStyle(fg.opacity(0.6)).padding(.top, 4).fixedSize(horizontal: false, vertical: true)
            }
            Text("MHS Today \(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") · an independent student project · not endorsed by MHS")
                .font(.system(size: 12)).foregroundStyle(fg.opacity(0.5)).padding(.top, 24).fixedSize(horizontal: false, vertical: true)
        }
    }

    private static let steps = [
        "1. On a computer, open a private window and sign in at mhstoday.com.",
        "2. Press F12 → Storage (Firefox) or Application (Chrome) → Cookies → https://mhstoday.com.",
        "3. Copy the value of __Host-mhs_sid and get it to this phone (a note to yourself, say).",
        "4. Close the window without signing out. Copy the value on this phone, then tap Paste and sign in.",
    ]

    private func link(_ value: String) {
        busy = true
        Task {
            if await model.signIn(with: value) { session = ""; message = "Signed in as \(model.snap.userName ?? "you")" } else { message = nil }
            busy = false
        }
    }
}
