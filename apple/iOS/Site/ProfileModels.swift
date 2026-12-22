import SwiftUI

// What the Profile page reads (the Android app's data/Models.kt User and SchoolCal, ProfileScreen's Feed).

struct ProfileUser: Hashable {
    var name = "", role: String?, grade: Int?, pronouns = "", bio = ""
    var interests: [String] = []
    var emoji = "", color = "blue"
    var profileLocked = false, shareSchedule = false, searchable = false
    var shareDefault = "full"
    var suggestShow = true, suggestViaFriends = true, suggestViaClasses = true
    var hiddenSuggestions = 0
    var teacher: Bool { role == "teacher" }

    init?(_ o: JSON?) {
        guard let o else { return nil }
        name = o.string("name"); role = o.str("role")
        grade = o.int("grade").flatMap { $0 > 0 ? $0 : nil } ?? (o.str("grade").flatMap { Int($0) }.flatMap { $0 > 0 ? $0 : nil })
        pronouns = o.string("pronouns"); bio = o.string("bio"); interests = o.strings("interests")
        let a = o.obj("avatar")
        emoji = a?.string("emoji") ?? ""; color = a?.str("color") ?? "blue"
        profileLocked = o.bool("profileLocked"); shareSchedule = o.bool("shareSchedule"); searchable = o.bool("searchable")
        shareDefault = o.str("shareDefault") ?? "full"
        let s = o.obj("suggest")
        func flag(_ k: String) -> Bool { s?.has(k) == true ? s!.bool(k) : true }
        suggestShow = flag("show"); suggestViaFriends = flag("viaFriends"); suggestViaClasses = flag("viaClasses")
        hiddenSuggestions = o.int("hiddenSuggestions") ?? 0
    }
}

struct ProfileFeed: Hashable { let key, name, contains, url: String }
struct ProfileSchoolCal: Hashable { let id, label, name: String; let on: Bool; let events: Int; let updated: Bool }

struct ProfileData {
    let user: ProfileUser
    let feeds: [ProfileFeed]?
    let feedsBoth: Bool
    let schoolCals: [ProfileSchoolCal]
    let schoolCalsOn: Bool

    private static let calParts: [(key: String, name: String, contains: String)] = [
        ("", "Everything in one calendar", "School days, classes and assignments, events and clubs together."),
        ("school", "School days", "Each day's letter and hours, and days off."),
        ("classes", "Classes & assignments", "Tests, assignments, lesson plans, to-dos and study sessions."),
        ("events", "Events & clubs", "Your events and your groups' events."),
    ]

    static func feeds(_ o: JSON) -> [ProfileFeed]? {
        guard let url = o.str("url") else { return nil }
        let parts = o.obj("parts")
        return calParts.compactMap { p in
            let f: JSON
            if p.key.isEmpty { f = o } else if let part = parts?.obj(p.key) { f = part } else { return nil }
            var name = p.name
            if !p.key.isEmpty, let n = f.str("name") { name = n.hasPrefix("MHS Today · ") ? String(n.dropFirst("MHS Today · ".count)) : n }
            return ProfileFeed(key: p.key, name: name, contains: f.str("contains") ?? p.contains, url: f.str("url") ?? url)
        }
    }
}

/// The site's avatar colors and pictures (js/avatars.js).
enum ProfileAvatar {
    static let colors: [(key: String, hex: UInt32)] = [
        ("blue", 0x183890), ("gold", 0xD99B00), ("red", 0xC62828), ("green", 0x15803D),
        ("purple", 0x7C3AED), ("pink", 0xC2189B), ("teal", 0x0F766E), ("gray", 0x4B5563),
    ]
    static let emojis = [
        "🐎", "🦅", "🐺", "🦊", "🐻", "🐱", "🐶", "🐼", "🐸", "🦁", "🐯", "🐙", "🦋", "🐢", "🐧", "🦈",
        "⚽", "🏀", "🏈", "⚾", "🎾", "🏐", "🏒", "🏊", "🎸", "🎹", "🥁", "🎨", "🎭", "📚", "🔬", "💻",
        "🎮", "🎧", "📷", "🌟", "🔥", "🌈", "🍕", "☕",
    ]
    static func hex(_ key: String) -> UInt32 { colors.first { $0.key == key }?.hex ?? 0x183890 }
}

/// Your avatar: the picture (or initials) on your color.
struct ProfileAvatarView: View {
    let name: String, emoji: String, color: String
    var size: CGFloat = 32
    var body: some View {
        let e = ProfileAvatar.emojis.contains(emoji) ? emoji : nil
        Text(e ?? AvatarView.initials(name)).font(.system(size: size * (e != nil ? 0.5 : 0.38), weight: .bold)).foregroundStyle(.white)
            .frame(width: size, height: size).background(Color(hex: ProfileAvatar.hex(color)), in: Circle())
    }
}
