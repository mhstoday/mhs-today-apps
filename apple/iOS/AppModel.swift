import SwiftUI
import WidgetKit
import MhsCore

/// The app's state: the saved copy (Snapshot), kept up to date, plus signing in and the options.
@MainActor
final class AppModel: ObservableObject {
    @Published private(set) var snap = Snapshot()
    @Published private(set) var syncing = false
    @Published var signInMessage: String?
    /// A web page open inside the app (see WebPageView): nothing in the app opens Safari.
    @Published var webPage: WebPage?
    private let repo = MhsEnv.repo
    let timer = ClassTimerController()
    private let google = GoogleSignIn()

    init() {
        snap = AppModel.preview(repo.load())
        // a page was told the session ended (401): signed out, as a sync would find
        NotificationCenter.default.addObserver(forName: .mhsSessionEnded, object: nil, queue: .main) { [weak self] _ in
            Task { @MainActor in
                guard let self, !Demo.on else { return }
                self.repo.forget(ended: true)
                Site.forget()
                self.reload()
            }
        }
    }

    /// The session, for showing mhstoday.com pages signed in inside the app.
    var token: String? { repo.token }

    /// Debug builds only, for simulator screenshots. `-demo YES` shows a sample student's classes (as the Android
    /// preview build does), to see the signed-in pages without an account. Nothing is saved.
    private static func preview(_ s: Snapshot) -> Snapshot {
        #if DEBUG
        let args = UserDefaults.standard
        var d = s
        // `-at 2026-12-21T10:05`: pretend it is that moment (school time), to look at a school day on a weekend
        if let at = args.string(forKey: "at"), let cal = d.calendar {
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd'T'HH:mm"
            f.timeZone = TimeZone(identifier: cal.tz) ?? .current
            if let t = f.date(from: at) { d.offsetMs = Int64(t.timeIntervalSinceNow * 1000) }
        }
        // `-theme light|dark|black`, `-accent blue|green|pink|plain|gold`: Simple mode's look, without saving it
        if let t = args.string(forKey: "theme") { d.options.theme = t }
        if let a = args.string(forKey: "accent") { d.options.accent = a }
        if args.bool(forKey: "seconds") { d.options.seconds = true }
        if args.bool(forKey: "timer") { d.options.classTimer = true }   // the Live Activity, without saving the option
        guard args.bool(forKey: "demo") else { return d }
        d.signedIn = true; d.userName = "Sam Student"; d.signInEnded = false
        d.classes = [
            "yellow": SchoolClass(name: "English 10", teacher: "Ms. Park", room: "214"),
            "red": SchoolClass(name: "Chemistry", teacher: "Mr. Olsen", room: "118"),
            "pink": SchoolClass(name: "Spanish 2", teacher: "Sra. Vega", room: "305", lunch: "B"),
            "green": SchoolClass(name: "Geometry", teacher: "Mr. Hale", room: "121", lunch: "A"),
            "orange": SchoolClass(name: "World History", teacher: "Ms. Reyes", room: "230"),
            "purple": SchoolClass(name: "Band", teacher: "Mr. Lund", room: "Band room"),
            "silver": SchoolClass(name: "PE", teacher: "Coach Dean", room: "Gym"),
            "blue": SchoolClass(name: "Art 1", teacher: "Ms. Ito", room: "140"),
            Bell.advisoryKey: SchoolClass(name: "Advisory", teacher: "Ms. Park", room: "214"),
        ]
        return d
        #else
        return s
        #endif
    }

    func start() async {
        WatchLink.shared.activate()
        await refreshAll()
        // announcements come as notifications
        await Announcements.askPermission()
        await Announcements.check()
        await Announcements.scheduleCheck()
    }

    /// Fresh calendar and classes (the saved copy shows meanwhile, or offline), then everything that shows them.
    func refreshAll() async {
        syncing = true
        await repo.sync()
        syncing = false
        reload()
    }

    func backgroundRefresh() async {
        await repo.sync()
        reload()
        await Announcements.check()
        await Announcements.scheduleCheck()
    }

    private func reload() {
        snap = AppModel.preview(repo.load())
        WidgetCenter.shared.reloadAllTimelines()
        WatchLink.shared.publish(token: repo.token, options: snap.options)
        Task { await timer.update(snap) }
    }

    func setOptions(_ o: Options) {
        repo.setOptions(o)
        reload()
    }

    func signIn(with pasted: String) async -> Bool {
        switch await repo.link(pasted) {
        case .linked: signInMessage = nil; reload(); return true
        case .failed(let m): signInMessage = m; return false
        }
    }

    /// "Sign in with Google": the system's sign-in sheet, then the new session is linked like a pasted one.
    func signInWithGoogle() async -> Bool {
        do {
            let session = try await google.run()
            return await signIn(with: session)
        } catch is GoogleSignIn.Cancelled {
            return false
        } catch {
            signInMessage = error.localizedDescription
            return false
        }
    }

    func signOut() async {
        await repo.signOut()
        Site.forget() // the pages' saved copies were this account's
        reload()
    }
}
