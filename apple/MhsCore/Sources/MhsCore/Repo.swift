import Foundation

/// Simple mode's options (the ones from the site that fit a phone or watch).
public struct Options: Codable, Equatable, Sendable {
    public var next = true
    public var schedule = true
    public var date = true
    public var seconds = false
    public var h24 = false
    public var minutes = false
    public var theme = "black"     // black | dark (the site's dark blue) | light
    public var accent = "gold"     // gold | blue | green | pink | plain
    public var keepAwake = false
    /// The class timer: a Live Activity on iPhone, a Smart Stack / watch-face countdown on Apple Watch.
    /// OFF until the person turns it on.
    public var classTimer = false
    public init() {}

    public init(from decoder: Decoder) throws {   // older saved copies lack newer keys
        let c = try decoder.container(keyedBy: Keys.self)
        let d = Options()
        next = try c.decodeIfPresent(Bool.self, forKey: .next) ?? d.next
        schedule = try c.decodeIfPresent(Bool.self, forKey: .schedule) ?? d.schedule
        date = try c.decodeIfPresent(Bool.self, forKey: .date) ?? d.date
        seconds = try c.decodeIfPresent(Bool.self, forKey: .seconds) ?? d.seconds
        h24 = try c.decodeIfPresent(Bool.self, forKey: .h24) ?? d.h24
        minutes = try c.decodeIfPresent(Bool.self, forKey: .minutes) ?? d.minutes
        theme = try c.decodeIfPresent(String.self, forKey: .theme) ?? d.theme
        accent = try c.decodeIfPresent(String.self, forKey: .accent) ?? d.accent
        keepAwake = try c.decodeIfPresent(Bool.self, forKey: .keepAwake) ?? d.keepAwake
        classTimer = try c.decodeIfPresent(Bool.self, forKey: .classTimer) ?? d.classTimer
    }
    enum Keys: String, CodingKey { case next, schedule, date, seconds, h24, minutes, theme, accent, keepAwake, classTimer }
}

/// What Simple mode needs, as last saved on the device.
public struct Snapshot: Sendable {
    public var calendar: SchoolCalendar?
    public var offsetMs: Int64 = 0
    public var classes: [String: SchoolClass] = [:]
    public var signedIn = false
    public var userName: String?
    public var signInEnded = false
    public var lastSync: Date?
    public var offline = false
    public var options = Options()

    public init() {}

    /// The bells from now on, for widgets, complications and Live Activities; nil until a calendar is saved.
    public func timeline(now: Date = Date()) -> DayTimeline.Day? {
        calendar.map { DayTimeline.build(calendar: $0, classes: classes, offsetMs: offsetMs, h24: options.h24, now: now) }
    }

    /// The state right now.
    public func state(now: Date = Date()) -> SimpleState? {
        guard let calendar else { return nil }
        return SimpleMode(calendar: calendar, classes: classes, h24: options.h24)
            .state(SimpleMode.schoolNow(tz: calendar.tz, offsetMs: offsetMs, now: now))
    }
}

/// Where the saved copy lives and how the session is kept.
public protocol TokenStore: Sendable {
    func read() -> String?
    func write(_ token: String?)
}

/// Keeps the school calendar and your classes on the device (in the app group's folder, so the widgets, Live
/// Activity and watch app read the same copy), so Simple mode works with no connection. A sync (app opened, in the
/// background) refreshes the copy.
public final class Repo: @unchecked Sendable {
    public let folder: URL
    private let defaults: UserDefaults
    private let tokens: TokenStore
    private let lock = NSLock()

    public init(folder: URL, defaults: UserDefaults, tokens: TokenStore) {
        self.folder = folder; self.defaults = defaults; self.tokens = tokens
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    }

    private var calendarFile: URL { folder.appendingPathComponent("calendar.json") }
    private var classesFile: URL { folder.appendingPathComponent("classes.json") }

    public var token: String? { tokens.read() }

    public func load() -> Snapshot {
        var s = Snapshot()
        if let d = try? Data(contentsOf: calendarFile),
           let o = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any], let cal = o["calendar"] as? [String: Any] {
            s.calendar = SchoolCalendar.from(tz: o["tz"] as? String ?? "America/Chicago", calendar: cal)
            let off = Int64(defaults.integer(forKey: "clockOffset"))
            s.offsetMs = abs(off) >= Repo.minClockFixMs ? off : 0
        }
        s.signedIn = token != nil
        if s.signedIn, let d = try? Data(contentsOf: classesFile) { s.classes = Bell.classes(from: try? JSONSerialization.jsonObject(with: d)) }
        s.userName = defaults.string(forKey: "name")
        s.signInEnded = defaults.bool(forKey: "ended")
        let t = defaults.double(forKey: "synced")
        s.lastSync = t > 0 ? Date(timeIntervalSince1970: t) : nil
        s.offline = defaults.bool(forKey: "offline")
        if let d = defaults.data(forKey: "options"), let o = try? JSONDecoder().decode(Options.self, from: d) { s.options = o }
        return s
    }

    public func setOptions(_ o: Options) {
        defaults.set(try? JSONEncoder().encode(o), forKey: "options")
    }

    static let maxRoundTripMs = 3_000.0
    static let minClockFixMs: Int64 = 2 * 60_000

    private func writeAtomic(_ url: URL, _ data: Data) { try? data.write(to: url, options: .atomic) }

    /// Fetches the calendar (and your classes when signed in). Keeps the saved copy when offline.
    @discardableResult
    public func sync() async -> Bool {
        do {
            let started = Date()
            let cal = try await Api.calendar()
            let took = Date().timeIntervalSince(started) * 1000
            writeAtomic(calendarFile, try JSONSerialization.data(withJSONObject: cal))
            // The device's own clock is set from the network and is right, so it is used as is; the server's clock
            // only counts when the request was quick and the device's clock is clearly wrong.
            if took < Repo.maxRoundTripMs, let server = (cal["serverTime"] as? NSNumber)?.doubleValue {
                let measured = server - (started.timeIntervalSince1970 * 1000 + took / 2)
                defaults.set(abs(measured) >= Double(Repo.minClockFixMs) ? Int(measured) : 0, forKey: "clockOffset")
            }
            if let t = token { try await syncAccount(t) }
            defaults.set(Date().timeIntervalSince1970, forKey: "synced")
            defaults.set(false, forKey: "offline")
            return true
        } catch {
            defaults.set(true, forKey: "offline")
            return false
        }
    }

    private func syncAccount(_ t: String) async throws {
        guard let user = try await Api.me(t)["user"] as? [String: Any] else { // the session is over (60 days, or signed out elsewhere)
            forget(ended: true); return
        }
        defaults.set(Repo.displayName(user), forKey: "name"); defaults.set(false, forKey: "ended")
        // as simple.js does: no classes until the Privacy & Terms are agreed to on the site
        if (user["mustAgree"] as? Bool) != true {
            writeAtomic(classesFile, try JSONSerialization.data(withJSONObject: try await Api.classes(t)))
        }
    }

    static func displayName(_ user: [String: Any]) -> String {
        for k in ["displayName", "name"] { if let s = user[k] as? String, !s.isEmpty { return s } }
        return "your account"
    }

    public enum LinkResult: Sendable { case linked(String), failed(String) }

    /// Signs in with a session from the site (checked with /api/me first).
    public func link(_ input: String?) async -> LinkResult {
        guard let t = Api.cleanToken(input) else { return .failed("That doesn't look like an MHS Today session.") }
        let user: [String: Any]?
        do { user = try await Api.me(t)["user"] as? [String: Any] }
        catch { return .failed("Can't reach mhstoday.com: \(error.localizedDescription)") }
        guard let user else { return .failed("mhstoday.com doesn't know that session. Sign in again and try once more.") }
        tokens.write(t)
        defaults.set(Repo.displayName(user), forKey: "name"); defaults.set(false, forKey: "ended")
        try? FileManager.default.removeItem(at: classesFile)
        await sync()
        return .linked(Repo.displayName(user))
    }

    /// Signs out: ends the session on the site too (when it can be reached) and forgets your classes.
    public func signOut() async {
        if let t = token { await Api.logout(t) }
        forget(ended: false)
    }

    public func forget(ended: Bool) {
        tokens.write(nil)
        defaults.removeObject(forKey: "name"); defaults.set(ended, forKey: "ended")
        try? FileManager.default.removeItem(at: classesFile)
    }
}
