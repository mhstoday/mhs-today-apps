import Foundation
import WatchConnectivity
import MhsCore

/// Signing in (and the options) on the iPhone does the same on the Apple Watch, over the watch's own connection
/// to the phone (WatchConnectivity's application context: the newest state, delivered when the other side wakes).
/// The session is only ever sent to the paired watch, never anywhere else.
final class WatchLink: NSObject, WCSessionDelegate, @unchecked Sendable {
    static let shared = WatchLink()
    /// Called on the receiving side (the watch) with a new session (nil: signed out) and the options.
    var onReceive: (@Sendable (String?, Options?) -> Void)?

    func activate() {
        guard WCSession.isSupported() else { return }
        WCSession.default.delegate = self
        WCSession.default.activate()
    }

    #if os(iOS)
    /// iPhone → watch: the current session and options.
    func publish(token: String?, options: Options) {
        guard WCSession.isSupported(), WCSession.default.activationState == .activated, WCSession.default.isWatchAppInstalled else { return }
        var ctx: [String: Any] = ["session": token ?? "", "stamp": Date().timeIntervalSince1970]
        if let d = try? JSONEncoder().encode(options) { ctx["options"] = d }
        try? WCSession.default.updateApplicationContext(ctx)
    }
    func sessionDidBecomeInactive(_ session: WCSession) {}
    func sessionDidDeactivate(_ session: WCSession) { session.activate() }
    #endif

    func session(_ session: WCSession, activationDidCompleteWith state: WCSessionActivationState, error: Error?) {
        #if os(watchOS)
        if state == .activated { handle(session.receivedApplicationContext) }
        #endif
    }

    func session(_ session: WCSession, didReceiveApplicationContext ctx: [String: Any]) { handle(ctx) }

    private func handle(_ ctx: [String: Any]) {
        guard let t = ctx["session"] as? String else { return }
        let o = (ctx["options"] as? Data).flatMap { try? JSONDecoder().decode(Options.self, from: $0) }
        onReceive?(t.isEmpty ? nil : t, o)
    }
}
