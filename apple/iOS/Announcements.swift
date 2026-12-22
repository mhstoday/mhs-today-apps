import Foundation
import BackgroundTasks
import UserNotifications
import MhsCore

/// A notification for each new announcement an admin posts (Admin → Announcements; GET /api/notices, which anyone
/// can read). Checked each time the app opens and when iOS wakes it in the background (as often as iOS allows,
/// asked for every 30 minutes). A paired Apple Watch shows them too, as it does all iPhone notifications.
/// The first check after installing only remembers what's already up, so nobody gets a pile of old ones.
@MainActor
enum Announcements {
    private static let seenKey = "announcements.seen"

    /// Asks once whether the app may show notifications (iOS remembers the answer).
    static func askPermission() async {
        _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
    }

    /// Looks for new announcements and notifies about them.
    static func check() async {
        #if DEBUG
        // `-testAnnouncement "text"`: a made-up new announcement, to see the notification in the simulator
        if let t = UserDefaults.standard.string(forKey: "testAnnouncement") {
            UserDefaults.standard.set([String](), forKey: seenKey)
            await notifyNew([["id": UUID().uuidString, "text": t, "urgent": false]])
            return
        }
        #endif
        guard let answer = try? await Api.call("GET", "/api/notices", token: nil) as? [String: Any],
              let list = answer["announcements"] as? [[String: Any]] else { return }
        await notifyNew(list)
    }

    /// Notifies about the announcements in `list` (the site's answer) that haven't been seen yet.
    private static func notifyNew(_ list: [[String: Any]]) async {
        let d = UserDefaults.standard
        let first = d.object(forKey: seenKey) == nil
        let seen = Set(d.stringArray(forKey: seenKey) ?? [])
        let ids = list.compactMap { $0["id"] as? String }
        if !first {
            let center = UNUserNotificationCenter.current()
            for a in list {
                guard let id = a["id"] as? String, !seen.contains(id), let text = a["text"] as? String else { continue }
                let urgent = a["urgent"] as? Bool ?? false
                let content = UNMutableNotificationContent()
                content.title = urgent ? "Urgent announcement" : "Announcement"
                content.body = text
                content.sound = .default
                content.threadIdentifier = "announcements"
                if urgent { content.interruptionLevel = .timeSensitive }
                try? await center.add(UNNotificationRequest(identifier: "announcement-\(id)", content: content, trigger: nil))
            }
        }
        d.set(ids, forKey: seenKey) // what's up now (ids that are gone drop out)
    }

    /// Asks iOS to wake the app in about 30 minutes, unless a wake-up (for the class timer) is already asked for.
    static func scheduleCheck() async {
        let pending = await BGTaskScheduler.shared.pendingTaskRequests()
        if pending.contains(where: { $0.identifier == ClassTimerController.refreshID }) { return }
        let req = BGAppRefreshTaskRequest(identifier: ClassTimerController.refreshID)
        req.earliestBeginDate = Date().addingTimeInterval(30 * 60)
        try? BGTaskScheduler.shared.submit(req)
    }
}

/// Shows announcement notifications while the app is open too (iOS hides them by default then).
final class ForegroundNotifications: NSObject, UNUserNotificationCenterDelegate, @unchecked Sendable {
    static let shared = ForegroundNotifications()
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }
}
