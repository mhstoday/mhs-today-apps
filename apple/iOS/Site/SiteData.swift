import Foundation
import MhsCore

// The site's data for the pages built into the app (Assignments, Events, Calendar, Lunch, Friends, Groups, Links,
// editing classes), read the way the site's own pages read it: the same /api endpoints, with your session. The
// iPhone side of the Android app's data/SiteData.kt: each answer is saved, so a page shows the saved copy offline.

typealias JSON = [String: Any]

extension Dictionary where Key == String, Value == Any {
    /// The text at `key`, nil when missing, null or empty.
    func str(_ key: String) -> String? { (self[key] as? String).flatMap { $0.isEmpty ? nil : $0 } }
    /// The text at `key`, or "".
    func string(_ key: String) -> String { self[key] as? String ?? "" }
    func int(_ key: String) -> Int? { (self[key] as? NSNumber)?.intValue }
    func int64(_ key: String) -> Int64? { (self[key] as? NSNumber)?.int64Value }
    func double(_ key: String) -> Double? { (self[key] as? NSNumber)?.doubleValue }
    func bool(_ key: String) -> Bool { (self[key] as? NSNumber)?.boolValue ?? false }
    func has(_ key: String) -> Bool { self[key] != nil && !(self[key] is NSNull) }
    func obj(_ key: String) -> JSON? { self[key] as? JSON }
    func objs(_ key: String) -> [JSON] { self[key] as? [JSON] ?? [] }
    func strings(_ key: String) -> [String] { (self[key] as? [Any])?.compactMap { $0 as? String } ?? [] }
    /// A time in milliseconds (as the site sends them) as a Date.
    func date(_ key: String) -> Date? { double(key).map { Date(timeIntervalSince1970: $0 / 1000) } }
}

/// The "?a=b" part of a path, encoded.
func enc(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: .alphanumerics.union(CharacterSet(charactersIn: "-._~"))) ?? s }

enum SiteError: LocalizedError {
    case notSignedIn, offline, unreachable
    var errorDescription: String? {
        switch self {
        case .notSignedIn: return "Sign in to see this."
        case .offline: return "You're offline, and this page hasn't been saved on the phone yet."
        case .unreachable: return "Can't reach mhstoday.com. Check your connection and try again."
        }
    }
}

extension Notification.Name {
    /// The site said the session is no longer good (401): AppModel signs the app out.
    static let mhsSessionEnded = Notification.Name("app.mhstoday.sessionEnded")
}

@MainActor
enum Site {
    /// What a page gets: the answer, and when it was saved when it came from the saved copy (offline).
    struct Result { let value: Any; let savedAt: Date? }

    private static var token: String? { Demo.on ? nil : MhsEnv.repo.token }

    /// GET `path`; the saved copy when mhstoday.com can't be reached.
    static func get(_ path: String) async throws -> Result {
        if Demo.on, let v = Demo.get(path) { return Result(value: v, savedAt: nil) }
        let file = saved(path)
        do {
            let data = try await Api.send("GET", path, token: token)
            try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try? data.write(to: file, options: .atomic)
            return Result(value: parse(data), savedAt: nil)
        } catch let e as Api.HttpError {
            if e.status == 401 { ended(); throw SiteError.notSignedIn }
            throw e
        } catch {
            if let data = try? Data(contentsOf: file) {
                let at = (try? FileManager.default.attributesOfItem(atPath: file.path)[.modificationDate]) as? Date
                return Result(value: parse(data), savedAt: at ?? Date())
            }
            throw SiteError.offline
        }
    }

    static func obj(_ path: String) async throws -> JSON { try await get(path).value as? JSON ?? [:] }
    static func arr(_ path: String) async throws -> [JSON] { try await get(path).value as? [JSON] ?? [] }

    /// A change (POST, PUT, DELETE), with a JSON `body`: needs the connection.
    @discardableResult
    static func send(_ method: String, _ path: String, _ body: JSON? = nil) async throws -> Any {
        if Demo.on { return JSON() } // the demo: nothing is sent
        guard let token else { throw SiteError.notSignedIn }
        let data = try body.map { try JSONSerialization.data(withJSONObject: $0) }
        do {
            return parse(try await Api.send(method, path, token: token, body: data))
        } catch let e as Api.HttpError {
            if e.status == 401 { ended(); throw SiteError.notSignedIn }
            throw e
        } catch is URLError {
            throw SiteError.unreachable
        }
    }

    /// Everything saved, gone (on sign-out).
    static func forget() { try? FileManager.default.removeItem(at: folder) }

    private static let folder = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("site", isDirectory: true)
    private static func saved(_ path: String) -> URL {
        let name = path.unicodeScalars.map { CharacterSet.alphanumerics.contains($0) ? String($0) : "_" }.joined()
        return folder.appendingPathComponent(String(name.prefix(150)) + ".json")
    }
    private static func parse(_ data: Data) -> Any {
        if data.isEmpty { return JSON() }
        return (try? JSONSerialization.jsonObject(with: data, options: [.fragmentsAllowed])) ?? JSON()
    }
    private static func ended() {
        Task { @MainActor in NotificationCenter.default.post(name: .mhsSessionEnded, object: nil) }
    }
}

/// Debug builds started with `-demo YES -demofile /path/demo.json`: the Android preview build's sample answers
/// (phone/src/preview/assets/demo.json), to look at the signed-in pages in the simulator without an account.
/// Anything not in the sample comes from mhstoday.com. Release builds: always off.
enum Demo {
    static var on: Bool {
        #if DEBUG
        return UserDefaults.standard.bool(forKey: "demo")
        #else
        return false
        #endif
    }

    nonisolated(unsafe) private static var data: JSON?

    private static func load() -> JSON {
        if let data { return data }
        #if DEBUG
        guard let path = UserDefaults.standard.string(forKey: "demofile"), var text = try? String(contentsOfFile: path, encoding: .utf8) else { return [:] }
        // "@+3" is the date 3 days from today; "@ms-1.5" is the time a day and a half ago, in milliseconds
        let now = Date().timeIntervalSince1970 * 1000
        text = text.replacing(/"@ms([+-][0-9.]+)"/) { m in String(Int64(now + (Double(m.1) ?? 0) * 86_400_000)) }
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"
        text = text.replacing(/@([+-][0-9]+)/) { m in f.string(from: Date().addingTimeInterval(Double(Int(m.1) ?? 0) * 86_400)) }
        let d = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? JSON ?? [:]
        data = d
        return d
        #else
        return [:]
        #endif
    }

    /// The sample answer for `path`, or nil to ask mhstoday.com.
    static func get(_ path: String) -> Any? {
        let d = load()
        let bare = String(path.split(separator: "?", maxSplits: 1).first ?? "")
        if let v = d[path] ?? d[bare] { return v }
        // a group without its own sample: its card from the list, and an empty board
        if let m = bare.wholeMatch(of: /\/api\/groups\/([^\/?]+)(\/board)?/) {
            if m.2 != nil { return ["posts": [Any](), "polls": [Any]()] as JSON }
            if let g = (d["/api/groups"] as? [JSON])?.first(where: { $0.string("id") == String(m.1) }) {
                var copy = g
                copy["links"] = [Any](); copy["canManage"] = false
                copy["members"] = ["member", "leader"].contains(g.string("myRole")) ? [Any]() : NSNull()
                return copy
            }
        }
        if bare.hasPrefix("/api/events") { return [Any]() }
        return nil
    }
}
