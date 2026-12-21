import SwiftUI
import MhsCore

/// The colors Simple mode uses (the site's: black, dark blue, light; gold, blue, green, pink or plain accents).
extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
    static func block(_ key: String?) -> Color? { key.flatMap { Bell.blockColors[$0] }.map { Color(hex: $0) } }
}

/// The same values as the Android app's Theme.kt (the site's style.css: sm-theme-*, sm-accent-*).
enum Palette {
    static func background(_ theme: String) -> Color {
        switch theme { case "light": return Color(hex: 0xF4F6FB); case "dark": return Color(hex: 0x0B1636); default: return .black }
    }
    static func foreground(_ theme: String) -> Color { theme == "light" ? Color(hex: 0x0B1636) : .white }
    static func accent(_ name: String, theme: String = "black") -> Color {
        let light = theme == "light"
        switch name {
        case "blue": return Color(hex: light ? 0x1D4FC4 : 0x7CB7FF)
        case "green": return Color(hex: light ? 0x0F7A45 : 0x6EE7A0)
        case "pink": return Color(hex: light ? 0xB8175A : 0xFF8FC7)
        case "plain": return foreground(theme)
        default: return Color(hex: light ? 0x8A5D00 : 0xFFD84D) // gold
        }
    }
}

/// The text shown for a countdown: it ticks by itself (no updates needed) until `until`.
struct CountdownText: View {
    let from: Date, until: Date
    var body: some View {
        if until <= from { Text("0:00") }
        else { Text(timerInterval: from...until, countsDown: true, showsHours: until.timeIntervalSince(from) >= 3600) }
    }
}
