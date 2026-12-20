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

    init() { snap = repo.load() }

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
        snap = repo.load()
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
