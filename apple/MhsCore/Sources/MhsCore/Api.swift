import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// The MHS Today endpoints the apps use, read the same way the site's own pages read them:
///   GET /api/calendar   the school calendar (public)
///   GET /api/me         who you are, if signed in
///   GET /api/classes    your classes (signed in)
///   POST /api/logout    ends this device's session
/// Signed in means sending the site's session cookie, which the app was given by signing in (see SignIn).
public enum Api {
    public static let base = "https://mhstoday.com"
    /// The site's session cookie: __Host-mhs_sid over https.
    public static let cookie = "__Host-mhs_sid"
    nonisolated(unsafe) public static var userAgent = "MHS-Today"

    public struct HttpError: Error, LocalizedError {
        public let status: Int, message: String
        public var errorDescription: String? { message }
    }

    /// The raw answer to `method` `path` (with a JSON `body` for POST/PUT/DELETE).
    public static func send(_ method: String, _ path: String, token: String?, body: Data? = nil) async throws -> Data {
        var req = URLRequest(url: URL(string: base + path)!, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 20)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("mhs", forHTTPHeaderField: "X-Requested-With") // what the site's pages send (its CSRF check)
        req.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        // the cookie is set by hand, so URLSession's own cookie jar can't mix two accounts up
        req.httpShouldHandleCookies = false
        if let token { req.setValue("\(cookie)=\(token)", forHTTPHeaderField: "Cookie") }
        if method != "GET" {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = body ?? Data("{}".utf8)
        }
        let (data, resp) = try await session.data(for: req)
        let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if !(200...299).contains(status) {
            let msg = ((try? JSONSerialization.jsonObject(with: data)) as? [String: Any])?["error"] as? String ?? ""
            throw HttpError(status: status, message: msg.isEmpty ? "Something went wrong (\(status))" : msg)
        }
        return data
    }

    private static let session: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.httpCookieStorage = nil
        return URLSession(configuration: c)
    }()

    /// `send`, read as JSON ([String: Any], [Any], or nil for an empty answer).
    public static func call(_ method: String, _ path: String, token: String?, body: Data? = nil) async throws -> Any? {
        let data = try await send(method, path, token: token, body: body)
        if data.allSatisfy({ $0 == 0x20 || $0 == 0x0a || $0 == 0x0d || $0 == 0x09 }) { return nil }
        return try? JSONSerialization.jsonObject(with: data, options: [.fragmentsAllowed])
    }

    private static func object(_ method: String, _ path: String, _ token: String?) async throws -> [String: Any] {
        (try await call(method, path, token: token) as? [String: Any]) ?? [:]
    }

    public static func calendar() async throws -> [String: Any] { try await object("GET", "/api/calendar", nil) }
    public static func me(_ token: String?) async throws -> [String: Any] { try await object("GET", "/api/me", token) }
    public static func classes(_ token: String) async throws -> [String: Any] { try await object("GET", "/api/classes", token) }
    public static func logout(_ token: String) async { _ = try? await object("POST", "/api/logout", token) }

    /// The session from whatever was pasted: the cookie's value, "__Host-mhs_sid=value", or a whole Cookie header
    /// copied from the browser. nil when it can't be one (the site's are 43 characters).
    public static func cleanToken(_ input: String?) -> String? {
        guard var s = input?.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "\"'")) else { return nil }
        if let r = s.range(of: #"(?:^|[;\s])(?:__Host-)?mhs_sid=([^;\s]+)"#, options: .regularExpression) {
            let hit = String(s[r])
            if let eq = hit.firstIndex(of: "=") { s = String(hit[hit.index(after: eq)...]) }
        }
        s = s.removingPercentEncoding ?? s
        return s.range(of: #"^[A-Za-z0-9_-]{20,100}$"#, options: .regularExpression) != nil ? s : nil
    }
}
