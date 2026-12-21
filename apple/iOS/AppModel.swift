import SwiftUI
import WidgetKit
import MhsCore

/// The app's state: the saved copy (Snapshot), kept up to date, plus signing in and the options.
@MainActor
final class AppModel: ObservableObject {
    @Published private(set) var snap = Snapshot()
    @Published private(set) var syncing = false
    @Published var signInMessage: String?
    private let repo = MhsEnv.repo
    let timer = ClassTimerController()

    init() { snap = AppModel.preview(repo.load()) }

    /// Debug builds started with `-demo YES` show a sample student's classes (as the Android preview build does),
    /// to see the signed-in pages in the simulator without an account. Nothing is saved.
    private static func preview(_ s: Snapshot) -> Snapshot {
        #if DEBUG
        guard UserDefaults.standard.bool(forKey: "demo") else { return s }
        var d = s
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

    func signOut() async {
        await repo.signOut()
        reload()
    }
}
