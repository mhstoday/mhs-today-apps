import SwiftUI
import BackgroundTasks
import UserNotifications
import MhsCore

@main
struct MhsTodayApp: App {
    @StateObject private var model = AppModel()
    @Environment(\.scenePhase) private var phase

    init() {
        Api.userAgent = "MHS-Today/\(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1") (iOS)"
        UNUserNotificationCenter.current().delegate = ForegroundNotifications.shared
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .task { await model.start() }
                .onChange(of: phase) { _, p in if p == .active { Task { await model.refreshAll(); await Announcements.check() } } }
        }
        // iOS wakes the app near each bell (when it decides to) so the Live Activity can move on to the next class
        .backgroundTask(.appRefresh(ClassTimerController.refreshID)) { await model.backgroundRefresh() }
    }
}
