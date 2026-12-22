import SwiftUI
import MhsCore

// Pieces the Friends and Groups pages share (the Android app's data/Models.kt Person / User / Avatar and
// SiteUi.kt's AvatarView, Forms.kt's ConfirmDialog), kept here so the other pages' files stay untouched.

/// js/avatars.js: an emoji, or initials, on one of the site's colors.
struct FriendsAvatar: Hashable {
    let emoji: String, color: String

    init(_ o: JSON?) {
        emoji = o?.string("emoji") ?? ""
        color = o?.str("color") ?? "blue"
    }

    static let colors: [String: UInt32] = [
        "blue": 0x183890, "gold": 0xD99B00, "red": 0xC62828, "green": 0x15803D,
        "purple": 0x7C3AED, "pink": 0xC2189B, "teal": 0x0F766E, "gray": 0x4B5563,
    ]
    static let emojis: Set<String> = [
        "🐎", "🦅", "🐺", "🦊", "🐻", "🐱", "🐶", "🐼", "🐸", "🦁", "🐯", "🐙", "🦋", "🐢", "🐧", "🦈",
        "⚽", "🏀", "🏈", "⚾", "🎾", "🏐", "🏒", "🏊", "🎸", "🎹", "🥁", "🎨", "🎭", "📚", "🔬", "💻",
        "🎮", "🎧", "📷", "🌟", "🔥", "🌈", "🍕", "☕",
    ]
}

/// The avatar circle: their emoji (one of the site's), else their initials, on their color.
struct FriendsAvatarView: View {
    let name: String?
    let avatar: FriendsAvatar
    var size: CGFloat = 32
    var body: some View {
        let emoji = FriendsAvatar.emojis.contains(avatar.emoji) ? avatar.emoji : nil
        Text(emoji ?? AvatarView.initials(name))
            .font(.system(size: size * (emoji != nil ? 0.5 : 0.38), weight: .bold)).foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(Color(hex: FriendsAvatar.colors[avatar.color] ?? FriendsAvatar.colors["blue"]!), in: Circle())
    }
}

/// Someone who isn't (yet) a friend: a request, a search result, a suggestion, a group member.
struct FriendsPerson: Identifiable, Hashable {
    let id: String, name: String
    let grade: Int?
    let avatar: FriendsAvatar
    let status: String?
    let mutual: Int, sharedClasses: Int

    init(_ o: JSON) {
        id = o.string("id"); name = o.string("name")
        grade = FriendsPerson.grade(o)
        avatar = FriendsAvatar(o.obj("avatar"))
        status = o.str("status"); mutual = o.int("mutual") ?? 0; sharedClasses = o.int("sharedClasses") ?? 0
    }

    static func grade(_ o: JSON) -> Int? { o.has("grade") ? o.int("grade").flatMap { $0 > 0 ? $0 : nil } : nil }
}

/// The signed-in person, as the Friends and Groups pages use it (/api/me's "user").
struct FriendsMe {
    let id: String?, name: String, role: String?, admin: Bool, friendCode: String?
    var teacher: Bool { role == "teacher" }

    /// From /api/me; signed out when there is no user.
    @MainActor static func load(_ f: Fetch) async throws -> FriendsMe {
        guard let u = try await f.obj("/api/me").obj("user") else { throw SiteError.notSignedIn }
        return FriendsMe(id: u.str("id"), name: u.string("name"), role: u.str("role"), admin: u.bool("admin"), friendCode: u.str("friendCode"))
    }
}

/// A text binding that keeps at most `max` characters (the site's maxlength).
func friendsLimited(_ b: Binding<String>, _ max: Int) -> Binding<String> {
    Binding(get: { b.wrappedValue }, set: { b.wrappedValue = String($0.prefix(max)) })
}

/// "Are you sure?" with the site's wording: `yes` (red) or Cancel (Forms.kt's ConfirmDialog).
struct FriendsConfirm: ViewModifier {
    let text: String
    var yes = "Delete"
    @Binding var shown: Bool
    let action: () -> Void
    func body(content: Content) -> some View {
        content.alert(text, isPresented: $shown) {
            Button(yes, role: .destructive, action: action)
            Button("Cancel", role: .cancel) {}
        }
    }
}

extension View {
    func friendsConfirm(_ text: String, yes: String = "Delete", shown: Binding<Bool>, action: @escaping () -> Void) -> some View {
        modifier(FriendsConfirm(text: text, yes: yes, shown: shown, action: action))
    }
}
