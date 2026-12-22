import SwiftUI
import MhsCore

/// The app's frame, laid out like the Android app (and the site on a phone): the blue bar on top, the pages as
/// cards, the tabs at the bottom, More in a sheet. Simple mode, its options and the account fill the whole screen
/// in Simple mode's own colors.
struct RootView: View {
    @EnvironmentObject var model: AppModel
    @StateObject private var system = SystemAppearance()
    /// the pages visited, most recent last: Back goes back through them
    @State private var stack = [RootView.firstScreen]
    @State private var more = RootView.launchFlag("more")

    enum Screen: String { case today, classes, simple, options, account, widgets }
    private static let tabs: Set<Screen> = [.today, .classes, .simple]

    // Debug builds can start on any page (`-screen simple`, `-more YES`), for screenshots in the simulator.
    private static var firstScreen: Screen {
        #if DEBUG
        if let s = UserDefaults.standard.string(forKey: "screen").flatMap(Screen.init(rawValue:)) { return s }
        #endif
        return .today
    }
    private static func launchFlag(_ key: String) -> Bool {
        #if DEBUG
        return UserDefaults.standard.bool(forKey: key)
        #else
        return false
        #endif
    }

    private func go(_ to: Screen) {
        if to == stack.last { return }
        stack = RootView.tabs.contains(to) ? [to] : stack + [to]
    }
    private func back() { stack = stack.count > 1 ? Array(stack.dropLast()) : [.today] }

    var body: some View {
        let screen = stack.last ?? .today
        let o = model.snap.options
        Group {
            switch screen {
            case .simple: SimpleView(onHome: { stack = [.today] }, onOptions: { go(.options) }, onAccount: { go(.account) })
            case .options: OptionsView(onBack: back)
            case .account: AccountView(onBack: back)
            #if DEBUG
            case .widgets: WidgetGallery()
            #endif
            default:
                SiteFrame(tab: screen, go: go, openMore: { more = true }) {
                    if screen == .classes { ClassesView(go: go) } else { TodayView(go: go) }
                }
                .environment(\.site, system.dark ? .dark : .light)
            }
        }
        // the site pages: white status bar text over the blue bar, in light mode too; Simple mode: its own theme
        .preferredColorScheme(screen == .today || screen == .classes ? .dark : (o.theme == "light" ? .light : .dark))
        .sheet(isPresented: $more) {
            MoreSheet(go: { more = false; go($0) }).environment(\.site, system.dark ? .dark : .light)
        }
        // signed out (here or because the session ended): pages for signed-in people go back to Today
        .onChange(of: model.snap.signedIn) { _, signedIn in if !signedIn && screen == .classes { stack = [.today] } }
    }
}

/// A site page in the frame: the blue bar on top (the M, MHS Today, you), the tabs below.
struct SiteFrame<Content: View>: View {
    @Environment(\.site) private var c
    @EnvironmentObject private var model: AppModel
    let tab: RootView.Screen
    let go: (RootView.Screen) -> Void
    let openMore: () -> Void
    @ViewBuilder var content: Content

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Button { go(.today) } label: {
                    HStack(spacing: 8) {
                        Image("logo-m").resizable().frame(width: 36, height: 28)
                        Text("MHS Today").font(.system(size: 18, weight: .bold)).foregroundStyle(.white)
                    }
                }.buttonStyle(.plain)
                Spacer()
                Button { go(.account) } label: {
                    if model.snap.signedIn { AvatarView(name: model.snap.userName, size: 30) }
                    else { Text("Sign in").font(.system(size: 15)).foregroundStyle(.white).padding(8) }
                }.buttonStyle(.plain)
            }
            .padding(.horizontal, 14).frame(height: 52)
            .background(c.nav.ignoresSafeArea(edges: .top))

            content.frame(maxWidth: .infinity, maxHeight: .infinity)

            HStack(spacing: 0) {
                ForEach(tabs, id: \.key) { t in
                    Button { if t.key == "more" { openMore() } else if let s = RootView.Screen(rawValue: t.key) { go(s) } } label: {
                        let on = t.key == tab.rawValue
                        VStack(spacing: 4) {
                            Image("icon-\(t.key)").resizable().frame(width: 22, height: 22)
                                .padding(.horizontal, 20).padding(.vertical, 4)
                                .background(on ? c.border : .clear, in: Capsule())
                            Text(t.label).font(.system(size: 11, weight: .medium)).lineLimit(1)
                        }
                        .foregroundStyle(on ? c.link : c.muted).frame(maxWidth: .infinity).padding(.top, 10).padding(.bottom, 6)
                        .contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityLabel(t.label)
                }
            }
            .background(c.card.ignoresSafeArea(edges: .bottom))
            .overlay(alignment: .top) { Rectangle().fill(c.border).frame(height: 1) }
        }
        .background(c.bg)
    }

    /// The tabs at the bottom. Signed out, only Today, Simple mode and Sign in (as on Android).
    private var tabs: [(key: String, label: String)] {
        model.snap.signedIn
            ? [("today", "Today"), ("classes", "Classes"), ("simple", "Simple"), ("more", "More")]
            : [("today", "Today"), ("simple", "Simple"), ("account", "Sign in")]
    }
}

/// More: the rest of the app, in a sheet that slides up.
struct MoreSheet: View {
    @Environment(\.site) private var c
    @Environment(\.openURL) private var openURL
    @EnvironmentObject private var model: AppModel
    let go: (RootView.Screen) -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                row("My classes", "Your classes by color block, and your lunch") { go(.classes) }
                row("Simple mode", "A big clock and the time left, offline too") { go(.simple) }
                row("Simple mode options", "What Simple mode shows, its colors, the class timer") { go(.options) }
                row(model.snap.signedIn ? "Account" : "Sign in",
                    model.snap.signedIn ? "Signed in as \(model.snap.userName ?? "you") · update now, sign out" : "See your own classes") { go(.account) }
                Rectangle().fill(c.border).frame(height: 1).padding(.vertical, 8)
                // these pages are in the Android app; on iPhone they open on the site for now
                ForEach(MoreSheet.sitePages, id: \.path) { p in
                    row(p.title + " ↗", p.sub) { if let u = URL(string: Api.base + p.path) { openURL(u) } }
                }
                Muted("MHS Today \(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") · an independent student project · not endorsed by MHS", size: 12)
                    .padding(.top, 10)
            }
            .padding(.horizontal, 20).padding(.top, 24).padding(.bottom, 24).frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(c.card)
        .presentationDetents([.fraction(0.8), .large]).presentationDragIndicator(.visible).presentationBackground(c.card)
    }

    private static let sitePages: [(title: String, sub: String, path: String)] = [
        ("Assignments", "Classwork, tests and your own to-dos", "/classwork.html"),
        ("Events", "What's coming up at school", "/events.html"),
        ("Calendar", "The school year, day letters and days off", "/calendar.html"),
        ("Lunch", "Today's menu and who shares your lunch", "/lunch.html"),
        ("Friends", "Where your friends are, requests, your friend code", "/friends.html"),
        ("Groups", "Clubs, sports and student groups: boards, polls, events", "/groups.html"),
        ("Links", "Tools and important school links", "/links.html"),
    ]

    private func row(_ title: String, _ sub: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 1) { Strong(title, size: 16); Muted(sub, size: 13) }
                .padding(.vertical, 9).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}
