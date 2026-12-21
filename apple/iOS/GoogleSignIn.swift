import AuthenticationServices
import Foundation
import MhsCore
import UIKit

/// "Sign in with Google", with the site's own sign-in:
///
/// 1. The app asks mhstoday.com to start a sign-in (/auth/google?app=1), as a browser would, and keeps the sign-in
///    cookie it gets (which ties the sign-in to whoever started it).
/// 2. Google's page opens in the system's sign-in sheet (Google doesn't allow its sign-in inside an app's own web
///    view). Google sends that sheet back to mhstoday.com, which hands the answer on to the app (mhstoday://…).
/// 3. The app finishes the sign-in itself, with its cookie. The site answers with a session of the app's own.
@MainActor
final class GoogleSignIn: NSObject, ASWebAuthenticationPresentationContextProviding {
    struct Failure: Error, LocalizedError {
        let message: String
        var errorDescription: String? { message }
    }
    /// The person closed the sheet: nothing to say.
    struct Cancelled: Error {}

    private static let pendingCookie = "__Host-mhs_login" // the site's sign-in cookie (src/app.js, PENDING)
    private static let scheme = "mhstoday"
    private var sheet: ASWebAuthenticationSession?

    /// Runs the whole sign-in and gives back the new session (the value of the site's session cookie).
    func run() async throws -> String {
        let start = try await Self.get("/auth/google?app=1&next=index.html", cookie: nil)
        guard let location = start.location, let google = URL(string: location), google.host == "accounts.google.com" else {
            throw Failure(message: Self.errorText(start.location))
        }
        let state = URLComponents(url: google, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "state" }?.value ?? ""
        guard state.hasPrefix("app.") else { throw Failure(message: "mhstoday.com can't sign this app in with Google yet. Try again after the site is updated.") }
        guard let pending = start.cookies[Self.pendingCookie] else { throw Failure(message: "mhstoday.com didn't start the sign-in. Try again.") }

        let back = try await browse(google)
        let items = URLComponents(url: back, resolvingAgainstBaseURL: false)?.queryItems ?? []
        func item(_ n: String) -> String? { items.first { $0.name == n }?.value }
        if let e = item("error") { throw Failure(message: Self.errorText("/login.html?error=\(e)")) }
        guard let code = item("code"), item("state") == state else { throw Failure(message: "That sign-in didn't come back right. Try again.") }

        var finish = URLComponents()
        finish.path = "/auth/google/callback"
        finish.queryItems = [URLQueryItem(name: "code", value: code), URLQueryItem(name: "state", value: state)]
        let query = finish.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%2B") ?? ""
        let done = try await Self.get("/auth/google/callback?\(query)", cookie: "\(Self.pendingCookie)=\(pending)")
        guard let session = done.cookies[Api.cookie], !session.isEmpty else { throw Failure(message: Self.errorText(done.location)) }
        return session
    }

    private func browse(_ url: URL) async throws -> URL {
        try await withCheckedThrowingContinuation { (c: CheckedContinuation<URL, Error>) in
            let s = ASWebAuthenticationSession(url: url, callbackURLScheme: Self.scheme) { back, error in
                if let back { c.resume(returning: back) }
                else if (error as? ASWebAuthenticationSessionError)?.code == .canceledLogin { c.resume(throwing: Cancelled()) }
                else { c.resume(throwing: Failure(message: "The sign-in page couldn't open. Try again.")) }
            }
            s.presentationContextProvider = self
            s.prefersEphemeralWebBrowserSession = false // use the Google account already signed in on this phone
            sheet = s
            if !s.start() { c.resume(throwing: Failure(message: "The sign-in page couldn't open. Try again.")) }
        }
    }

    nonisolated func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        MainActor.assumeIsolated {
            let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
            return scenes.flatMap(\.windows).first { $0.isKeyWindow } ?? scenes.first.map { UIWindow(windowScene: $0) } ?? ASPresentationAnchor()
        }
    }

    // MARK: one request to the site, read as a browser would but without following the redirect

    private struct Answer { let location: String?; let cookies: [String: String] }

    private final class NoRedirects: NSObject, URLSessionTaskDelegate {
        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) { completionHandler(nil) }
    }

    private static func get(_ path: String, cookie: String?) async throws -> Answer {
        guard let url = URL(string: Api.base + path) else { throw Failure(message: "That sign-in didn't come back right. Try again.") }
        var req = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 20)
        req.setValue(Api.userAgent, forHTTPHeaderField: "User-Agent")
        req.httpShouldHandleCookies = false
        if let cookie { req.setValue(cookie, forHTTPHeaderField: "Cookie") }
        let config = URLSessionConfiguration.ephemeral
        config.httpCookieStorage = nil
        let session = URLSession(configuration: config)
        defer { session.finishTasksAndInvalidate() }
        let resp: URLResponse
        do { (_, resp) = try await session.data(for: req, delegate: NoRedirects()) }
        catch { throw Failure(message: "Can't reach mhstoday.com. Check your connection and try again.") }
        guard let http = resp as? HTTPURLResponse else { throw Failure(message: "mhstoday.com didn't answer. Try again in a minute.") }
        var cookies: [String: String] = [:]
        let fields = http.allHeaderFields.reduce(into: [String: String]()) { if let k = $1.key as? String, let v = $1.value as? String { $0[k] = v } }
        for c in HTTPCookie.cookies(withResponseHeaderFields: fields, for: url) where !c.value.isEmpty { cookies[c.name] = c.value }
        return Answer(location: http.value(forHTTPHeaderField: "Location"), cookies: cookies)
    }

    /// What the site's sign-in page would say for the place it sent us (/login.html?error=…).
    private static func errorText(_ location: String?) -> String {
        let code = location.flatMap { URLComponents(string: $0)?.queryItems?.first { $0.name == "error" }?.value } ?? ""
        switch code {
        case "paused": return "Sign-in is paused on mhstoday.com right now. Try again later."
        case "locked": return "Sign-in is turned off on mhstoday.com right now."
        case "domain": return "Use your school Google account."
        case "denied": return "Google sign-in was cancelled."
        case "busy": return "Too many tries. Wait a minute and try again."
        case "config": return "Google sign-in isn't set up on mhstoday.com."
        case "state": return "That sign-in took too long or didn't match. Try again."
        default: return location == nil ? "mhstoday.com didn't answer. Try again in a minute." : "Google sign-in didn't work. Try again."
        }
    }
}
