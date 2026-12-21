import SwiftUI
import UIKit
import MhsCore

// The same look as the Android app (phone/…/ui/site/SiteUi.kt): the site's colors (public/css/style.css),
// light or dark with the phone, and its cards, badges, notices and buttons.

struct SiteColors {
    let dark: Bool
    let primary, onPrimary, link, gold, onGold, bg, card, text, muted, border, current, danger, ok, warnBg, warnText, nav: Color

    static let light = SiteColors(
        dark: false, primary: Color(hex: 0x183890), onPrimary: .white, link: Color(hex: 0x183890), gold: Color(hex: 0xF8DD23), onGold: Color(hex: 0x1C1A00),
        bg: Color(hex: 0xF4F6FB), card: .white, text: Color(hex: 0x1A1D23), muted: Color(hex: 0x566070), border: Color(hex: 0xDFE3EA),
        current: Color(hex: 0xFFF4C2), danger: Color(hex: 0xB42318), ok: Color(hex: 0x157347), warnBg: Color(hex: 0xFFF4D6), warnText: Color(hex: 0x6B4A00), nav: Color(hex: 0x183890))
    static let dark = SiteColors(
        dark: true, primary: Color(hex: 0x8AA4FF), onPrimary: Color(hex: 0x0B1224), link: Color(hex: 0x9BB0FF), gold: Color(hex: 0xF8DD23), onGold: Color(hex: 0x1C1A00),
        bg: Color(hex: 0x0E1320), card: Color(hex: 0x171D2C), text: Color(hex: 0xE8EBF2), muted: Color(hex: 0xA0AABB), border: Color(hex: 0x2B3448),
        current: Color(hex: 0x3B3412), danger: Color(hex: 0xFF8A80), ok: Color(hex: 0x6FD3A0), warnBg: Color(hex: 0x3B3412), warnText: Color(hex: 0xFFD97A), nav: Color(hex: 0x12296B))
}

private struct SiteKey: EnvironmentKey { static let defaultValue = SiteColors.light }
extension EnvironmentValues {
    var site: SiteColors { get { self[SiteKey.self] } set { self[SiteKey.self] = newValue } }
}

/// Whether the phone itself is in dark mode. The site pages keep the status bar's text white over the blue bar
/// (by asking for a dark window), so the usual `colorScheme` can't be used to tell: this reads the phone's own setting.
@MainActor
final class SystemAppearance: ObservableObject {
    @Published private(set) var dark = SystemAppearance.read()
    private var timer: Timer?

    init() {
        NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.refresh() }
        }
        // the phone can switch by itself at sunset while the app is open
        timer = Timer.scheduledTimer(withTimeInterval: 2, repeats: true) { [weak self] _ in Task { @MainActor in self?.refresh() } }
    }

    func refresh() { let d = SystemAppearance.read(); if d != dark { dark = d } }
    private static func read() -> Bool { UIScreen.main.traitCollection.userInterfaceStyle == .dark }
}

// MARK: text

struct Muted: View {
    @Environment(\.site) private var c
    let text: String; var size: CGFloat = 14
    init(_ text: String, size: CGFloat = 14) { self.text = text; self.size = size }
    var body: some View { Text(text).font(.system(size: size)).foregroundStyle(c.muted).fixedSize(horizontal: false, vertical: true) }
}

struct Strong: View {
    @Environment(\.site) private var c
    let text: String; var size: CGFloat = 16
    init(_ text: String, size: CGFloat = 16) { self.text = text; self.size = size }
    var body: some View { Text(text).font(.system(size: size, weight: .bold)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true) }
}

struct Badge: View {
    let text: String; let bg: Color; let fg: Color
    var body: some View {
        Text(text).font(.system(size: 12, weight: .bold)).lineLimit(1).foregroundStyle(fg)
            .padding(.horizontal, 8).padding(.vertical, 1).background(bg, in: Capsule())
    }
}

struct Dot: View {
    @Environment(\.site) private var c
    let color: UInt32?; var size: CGFloat = 10
    var body: some View { Circle().fill(color.map { Color(hex: $0) } ?? c.border).frame(width: size, height: size) }
}

// MARK: cards and notices

struct SiteCard<Content: View>: View {
    @Environment(\.site) private var c
    var title: String?
    var highlight = false
    var asideLabel: String?
    var aside: (() -> Void)?
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if title != nil || asideLabel != nil {
                HStack {
                    if let title { Text(title).font(.system(size: 19, weight: .bold)).foregroundStyle(c.text) }
                    Spacer(minLength: 0)
                    if let asideLabel, let aside { LinkButton(asideLabel, action: aside) }
                }
            }
            content
        }
        .padding(16).frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity)
        .background(highlight ? c.current : c.card, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(c.border, lineWidth: 1))
    }
}

struct Notice<Actions: View>: View {
    @Environment(\.site) private var c
    let text: String
    var error = false
    @ViewBuilder var actions: Actions

    init(_ text: String, error: Bool = false, @ViewBuilder actions: () -> Actions) { self.text = text; self.error = error; self.actions = actions() }

    var body: some View {
        let bg = error ? Color(hex: c.dark ? 0x4D1D1A : 0xFDE2E1) : c.warnBg
        let fg = error ? Color(hex: c.dark ? 0xFFC1BB : 0x8A1C14) : c.warnText
        HStack {
            Text(text).font(.system(size: 14)).foregroundStyle(fg).frame(maxWidth: .infinity, alignment: .leading)
            actions
        }
        .padding(.horizontal, 12).padding(.vertical, 8).frame(maxWidth: 720).background(bg, in: RoundedRectangle(cornerRadius: 10))
    }
}
extension Notice where Actions == EmptyView {
    init(_ text: String, error: Bool = false) { self.init(text, error: error) { EmptyView() } }
}

// MARK: buttons (the site's: a filled one, an outlined one, a link)

struct SmallButton: View {
    @Environment(\.site) private var c
    let text: String; var enabled = true; let action: () -> Void
    init(_ text: String, enabled: Bool = true, action: @escaping () -> Void) { self.text = text; self.enabled = enabled; self.action = action }
    var body: some View {
        Button(action: action) {
            Text(text).font(.system(size: 14, weight: .medium)).foregroundStyle(c.onPrimary).padding(.horizontal, 14).frame(height: 34)
                .background(c.primary.opacity(enabled ? 1 : 0.4), in: Capsule())
        }.buttonStyle(.plain).disabled(!enabled)
    }
}

struct SecondaryButton: View {
    @Environment(\.site) private var c
    let text: String; var enabled = true; let action: () -> Void
    init(_ text: String, enabled: Bool = true, action: @escaping () -> Void) { self.text = text; self.enabled = enabled; self.action = action }
    var body: some View {
        Button(action: action) {
            Text(text).font(.system(size: 14, weight: .medium)).foregroundStyle(c.text.opacity(enabled ? 1 : 0.4)).padding(.horizontal, 14).frame(height: 34)
                .overlay(Capsule().stroke(c.muted, lineWidth: 1)).contentShape(Capsule())
        }.buttonStyle(.plain).disabled(!enabled)
    }
}

struct LinkButton: View {
    @Environment(\.site) private var c
    let text: String; var danger = false; let action: () -> Void
    init(_ text: String, danger: Bool = false, action: @escaping () -> Void) { self.text = text; self.danger = danger; self.action = action }
    var body: some View {
        Button(action: action) {
            Text(text).font(.system(size: 14, weight: .medium)).foregroundStyle(danger ? c.danger : c.link).multilineTextAlignment(.leading)
                .padding(.horizontal, 6).frame(minHeight: 30).contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}

/// Buttons side by side, wrapping onto the next line when they don't fit (Compose's FlowRow).
struct FlowRow: Layout {
    var spacing: CGFloat = 8, lineSpacing: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let rows = arrange(proposal.width ?? .infinity, subviews)
        return CGSize(width: rows.map(\.width).max() ?? 0, height: rows.last.map { $0.y + $0.height } ?? 0)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for row in arrange(bounds.width, subviews) {
            var x = bounds.minX
            for i in row.items {
                let s = subviews[i].sizeThatFits(.unspecified)
                subviews[i].place(at: CGPoint(x: x, y: bounds.minY + row.y + (row.height - s.height) / 2), proposal: ProposedViewSize(s))
                x += s.width + spacing
            }
        }
    }

    private struct Line { var items: [Int] = []; var width: CGFloat = 0; var height: CGFloat = 0; var y: CGFloat = 0 }

    private func arrange(_ maxWidth: CGFloat, _ subviews: Subviews) -> [Line] {
        var rows: [Line] = [], cur = Line()
        for i in subviews.indices {
            let s = subviews[i].sizeThatFits(.unspecified)
            if !cur.items.isEmpty && cur.width + spacing + s.width > maxWidth {
                rows.append(cur)
                cur = Line(y: cur.y + cur.height + lineSpacing)
            }
            cur.width += (cur.items.isEmpty ? 0 : spacing) + s.width
            cur.height = max(cur.height, s.height)
            cur.items.append(i)
        }
        if !cur.items.isEmpty { rows.append(cur) }
        return rows
    }
}

// MARK: avatars (js/avatars.js): initials on a color

struct AvatarView: View {
    let name: String?; var size: CGFloat = 32
    var body: some View {
        Text(AvatarView.initials(name)).font(.system(size: size * 0.38, weight: .bold)).foregroundStyle(.white)
            .frame(width: size, height: size).background(Color(hex: 0xD99B00), in: Circle())
    }
    static func initials(_ name: String?) -> String {
        let parts = (name ?? "").filter { $0.isLetter || $0.isNumber || $0 == " " }.split(separator: " ")
        let first = parts.first?.first.map(String.init) ?? "?"
        let second = parts.dropFirst().first?.first.map(String.init) ?? ""
        return (first + second).uppercased()
    }
}

// MARK: a page: pull down to refresh, the cards in a column

struct SitePage<Content: View>: View {
    @Environment(\.site) private var c
    @EnvironmentObject private var model: AppModel
    @ViewBuilder var content: Content

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                if model.snap.offline, let t = model.snap.lastSync {
                    Notice("Offline · showing the copy saved \(ago(t))")
                }
                content
                Spacer(minLength: 24)
            }
            .padding(.horizontal, 14).padding(.vertical, 12).frame(maxWidth: .infinity)
        }
        .defaultScrollAnchor(debugScrollAnchor)
        .background(c.bg)
        .refreshable { await model.refreshAll() }
    }
}

struct PageTitle: View {
    @Environment(\.site) private var c
    let text: String; var sub: String?
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(text).font(.system(size: 26, weight: .bold)).foregroundStyle(c.text)
            if let sub { Muted(sub) }
        }.frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Debug builds started with `-bottom YES` open every page scrolled to its end (simulator screenshots can't scroll).
var debugScrollAnchor: UnitPoint {
    #if DEBUG
    if UserDefaults.standard.bool(forKey: "bottom") { return .bottom }
    #endif
    return .top
}

/// "just now", "5 min ago", "3 h ago", "2 days ago": as the Android app says it.
func ago(_ t: Date) -> String {
    let mins = Int(Date().timeIntervalSince(t) / 60)
    if mins < 1 { return "just now" }
    if mins < 60 { return "\(mins) min ago" }
    if mins < 48 * 60 { return "\(mins / 60) h ago" }
    return "\(mins / (24 * 60)) days ago"
}
