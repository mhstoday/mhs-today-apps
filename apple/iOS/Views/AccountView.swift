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
    @State private var other = false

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
                Text("See your own classes, rooms and lunch here, on your widgets and on your watch.")
                    .font(.system(size: 16)).foregroundStyle(fg.opacity(0.85)).fixedSize(horizontal: false, vertical: true)
                Button { google() } label: {
                    HStack(spacing: 10) {
                        if busy { ProgressView().tint(theme == "light" ? .white : .black) }
                        Text(busy ? "Signing in…" : "Sign in with Google").font(.system(size: 17, weight: .semibold))
                    }
                    .foregroundStyle(theme == "light" ? .white : .black)
                    .frame(maxWidth: .infinity).frame(height: 52)
                    .background(accent.opacity(busy ? 0.6 : 1), in: RoundedRectangle(cornerRadius: 26))
                }.buttonStyle(.plain).disabled(busy).padding(.top, 18)
                Text("Use your school Google account. Google's own page opens, and you come back here signed in.")
                    .font(.system(size: 13)).foregroundStyle(fg.opacity(0.6)).padding(.top, 8).fixedSize(horizontal: false, vertical: true)

                Button { withAnimation { other.toggle() } } label: {
                    Text(other ? "Hide the other way" : "Another way to sign in").font(.system(size: 14)).underline().foregroundStyle(fg.opacity(0.7))
                }.buttonStyle(.plain).padding(.top, 22)
                if other {
                    Text("Copy a session from a computer").font(.system(size: 15, weight: .semibold)).foregroundStyle(fg).padding(.top, 10)
                    ForEach(AccountView.steps, id: \.self) { s in
                        Text(s).font(.system(size: 14)).foregroundStyle(fg.opacity(0.8)).padding(.vertical, 2).fixedSize(horizontal: false, vertical: true)
                    }
                    SecureField("", text: $session, prompt: Text("Session").foregroundStyle(fg.opacity(0.5)))
                        .textInputAutocapitalization(.never).autocorrectionDisabled().foregroundStyle(fg)
                        .padding(.horizontal, 14).frame(height: 48)
                        .overlay(RoundedRectangle(cornerRadius: 6).stroke(fg.opacity(0.5), lineWidth: 1)).padding(.top, 10)
                    FlowRow {
                        OutlineButton("Sign in", fg: fg, enabled: !busy && !session.isEmpty) { link(session) }
                        OutlineButton("Paste and sign in", fg: fg, enabled: !busy) {
                            if let s = UIPasteboard.general.string, !s.isEmpty { link(s) } else { message = "Nothing to paste: copy the session first." }
                        }
                    }.padding(.top, 8)
                }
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

    private func google() {
        busy = true; message = nil
        Task {
            if await model.signInWithGoogle() { message = "Signed in as \(model.snap.userName ?? "you")" }
            busy = false
        }
    }

    private func link(_ value: String) {
        busy = true
        Task {
            if await model.signIn(with: value) { session = ""; message = "Signed in as \(model.snap.userName ?? "you")" } else { message = nil }
            busy = false
        }
    }
}
