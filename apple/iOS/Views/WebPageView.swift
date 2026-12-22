import SwiftUI
import WebKit
import MhsCore

/// A web page to show inside the app.
struct WebPage: Identifiable, Equatable {
    let id = UUID()
    let url: URL

    /// A page of mhstoday.com ("/classwork.html").
    static func site(_ path: String) -> WebPage? { URL(string: Api.base + path).map { WebPage(url: $0) } }

    /// The built-in page for a page of mhstoday.com, so the site's own links open the app's page, not a web view.
    var builtIn: RootView.Screen? {
        guard url.host?.replacingOccurrences(of: "www.", with: "") == "mhstoday.com" else { return nil }
        let pages: [String: RootView.Screen] = [
            "": .today, "/": .today, "/index.html": .today, "/classwork.html": .assignments, "/events.html": .events,
            "/calendar.html": .calendar, "/lunch.html": .lunch, "/friends.html": .friends, "/groups.html": .groups,
            "/links.html": .links, "/profile.html": .profile, "/schedule.html": .editClasses, "/feedback.html": .feedback,
        ]
        return pages[url.path]
    }
}

/// A web page shown inside the app (the site's pages from More, "Edit on mhstoday.com"), so nothing in the app
/// sends you out to Safari. Pages on mhstoday.com get the app's session, so you're signed in there too. Links
/// stay in here; only mail, phone and calendar links go to the app made for them.
struct WebPageView: View {
    @Environment(\.site) private var c
    @Environment(\.dismiss) private var dismiss
    let page: WebPage
    let token: String?
    @StateObject private var state = WebState()

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 4) {
                Button { dismiss() } label: {
                    Image(systemName: "xmark").font(.system(size: 17, weight: .semibold)).foregroundStyle(.white)
                        .frame(width: 44, height: 44)
                }.accessibilityLabel("Close")
                VStack(alignment: .leading, spacing: 0) {
                    Text(state.title.isEmpty ? state.host : state.title)
                        .font(.system(size: 16, weight: .bold)).foregroundStyle(.white).lineLimit(1)
                    if !state.host.isEmpty && state.title != state.host {
                        Text(state.host).font(.system(size: 12)).foregroundStyle(.white.opacity(0.75)).lineLimit(1)
                    }
                }
                Spacer(minLength: 4)
                if state.canGoBack {
                    Button { state.web?.goBack() } label: {
                        Image(systemName: "chevron.backward").font(.system(size: 17, weight: .semibold)).foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                    }.accessibilityLabel("Back")
                }
            }
            .padding(.horizontal, 6).frame(height: 52).background(c.nav)
            ZStack(alignment: .top) {
                WebViewBox(url: page.url, token: token, state: state)
                if state.progress > 0 && state.progress < 1 {
                    ProgressView(value: state.progress).tint(c.gold).frame(height: 2)
                }
            }
        }
        .background(c.nav.ignoresSafeArea(edges: .top))
        .background(c.bg)
        .preferredColorScheme(.dark) // white status bar text over the blue bar
    }
}

@MainActor
final class WebState: ObservableObject {
    @Published var title = ""
    @Published var host = ""
    @Published var progress = 0.0
    @Published var canGoBack = false
    weak var web: WKWebView?
    var watchers: [NSKeyValueObservation] = []
}

private struct WebViewBox: UIViewRepresentable {
    let url: URL
    let token: String?
    let state: WebState

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default()
        let web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = context.coordinator
        web.uiDelegate = context.coordinator
        web.allowsBackForwardNavigationGestures = true
        state.web = web
        state.host = url.host?.replacingOccurrences(of: "www.", with: "") ?? ""
        let s = state
        state.watchers = [
            web.observe(\.title) { w, _ in Task { @MainActor in s.title = w.title ?? "" } },
            web.observe(\.estimatedProgress) { w, _ in Task { @MainActor in s.progress = w.estimatedProgress } },
            web.observe(\.canGoBack) { w, _ in Task { @MainActor in s.canGoBack = w.canGoBack } },
            web.observe(\.url) { w, _ in Task { @MainActor in s.host = w.url?.host?.replacingOccurrences(of: "www.", with: "") ?? s.host } },
        ]
        // the app's session as the site's cookie, so mhstoday.com is signed in here (and signed out without one)
        let store = config.websiteDataStore.httpCookieStore
        let load = { web.load(URLRequest(url: url)) }
        store.getAllCookies { all in
            for old in all where old.name == Api.cookie { store.delete(old) }
            if let token, let cookie = HTTPCookie(properties: [
                .originURL: URL(string: Api.base)!, .path: "/", .name: Api.cookie, .value: token, .secure: "TRUE",
                HTTPCookiePropertyKey("HttpOnly"): "TRUE", .sameSitePolicy: "lax",
            ]) {
                store.setCookie(cookie) { load() }
            } else { load() }
        }
        return web
    }

    func updateUIView(_ web: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate, WKUIDelegate {
        func webView(_ web: WKWebView, decidePolicyFor action: WKNavigationAction,
                     decisionHandler: @escaping @MainActor (WKNavigationActionPolicy) -> Void) {
            guard let u = action.request.url, let scheme = u.scheme?.lowercased() else { return decisionHandler(.cancel) }
            if ["http", "https", "about", "blob", "data"].contains(scheme) { return decisionHandler(.allow) }
            // mail, phone and calendar links go to their own apps (never Safari); anything else is ignored
            if ["mailto", "tel", "sms", "webcal"].contains(scheme) { UIApplication.shared.open(u) }
            decisionHandler(.cancel)
        }

        /// target=_blank links (and window.open) open right here instead of a new window.
        func webView(_ web: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                     for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
            if action.targetFrame == nil, let u = action.request.url { web.load(URLRequest(url: u)) }
            return nil
        }
    }
}
