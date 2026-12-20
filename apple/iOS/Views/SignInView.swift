import SwiftUI
import MhsCore

/// MHS Today signs in with Google only, and Google won't sign in inside an app. So the app borrows a session from
/// a browser (the same one the Android app uses): sign in at mhstoday.com in a Private tab on a computer, copy the
/// `__Host-mhs_sid` cookie, close the window without signing out, and paste it here. The watch is signed in too.
struct SignInView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var pasted = ""
    @State private var working = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text("1. In a Private/Incognito window on a computer, sign in at mhstoday.com.\n2. Open the browser's developer tools › Storage (or Application) › Cookies › mhstoday.com, and copy the value of __Host-mhs_sid.\n3. Close the window without pressing Sign out.\n4. Paste it below.")
                        .font(.callout)
                }
                Section("Session") {
                    TextField("Paste the session here", text: $pasted, axis: .vertical)
                        .textInputAutocapitalization(.never).autocorrectionDisabled().lineLimit(3...5)
                    Button { paste() } label: { Label("Paste from clipboard", systemImage: "doc.on.clipboard") }
                }
                if let m = model.signInMessage { Section { Text(m).foregroundStyle(.red) } }
                Section {
                    Button { Task { working = true; if await model.signIn(with: pasted) { dismiss() }; working = false } } label: {
                        if working { ProgressView() } else { Text("Sign in") }
                    }.disabled(pasted.isEmpty || working)
                } footer: { Text("Use a fresh sign-in for each device: signing out on one device ends that session everywhere it's used.") }
            }
            .navigationTitle("Sign in")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }

    private func paste() { if let s = UIPasteboard.general.string { pasted = s } }
}
