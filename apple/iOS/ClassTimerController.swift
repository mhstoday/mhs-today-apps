import ActivityKit
import BackgroundTasks
import Foundation
import MhsCore

/// The optional class timer on iPhone: a Live Activity (lock screen, Dynamic Island, and on a paired Apple Watch's
/// Smart Stack) that names the class you're in and counts down to the bell. It is OFF until turned on in Settings.
///
/// The countdown and the progress bar tick by themselves. What a Live Activity can't do is change by itself at a
/// bell, so the app updates it when it is opened and asks iOS (BGAppRefreshTask) to wake it near the next bell;
/// iOS decides exactly when, so the class name can lag a little when the app isn't open. The activity is marked
/// stale at the bell so the system never shows an old class as current. (Instant, exact updates would need push
/// updates from a server, which needs an Apple developer account; see apple/README.md.)
@MainActor
final class ClassTimerController {
    static let refreshID = "app.mhstoday.refresh"

    func update(_ snap: Snapshot, now: Date = Date()) async {
        guard snap.options.classTimer, ActivityAuthorizationInfo().areActivitiesEnabled,
              let tl = snap.timeline(now: now), let entry = tl.entries.first else {
            await endAll()
            return
        }
        scheduleRefresh(at: entry.end ?? tl.midnight)
        guard let m = entry.moment(now: now) else { await endAll(); return }
        let state = ClassTimerAttributes.ContentState(title: m.title, subtitle: m.subtitle, next: m.next, start: m.start,
                                                      end: m.end, blockColor: m.blockColor, hasProgress: m.hasProgress)
        let content = ActivityContent(state: state, staleDate: m.end)
        if let a = Activity<ClassTimerAttributes>.activities.first {
            await a.update(content)
            for extra in Activity<ClassTimerAttributes>.activities.dropFirst() { await extra.end(nil, dismissalPolicy: .immediate) }
        } else {
            _ = try? Activity.request(attributes: ClassTimerAttributes(), content: content, pushType: nil)
        }
    }

    func endAll() async {
        for a in Activity<ClassTimerAttributes>.activities { await a.end(nil, dismissalPolicy: .immediate) }
    }

    private func scheduleRefresh(at date: Date) {
        let req = BGAppRefreshTaskRequest(identifier: Self.refreshID)
        req.earliestBeginDate = max(date, Date().addingTimeInterval(60))
        try? BGTaskScheduler.shared.submit(req)
    }
}
