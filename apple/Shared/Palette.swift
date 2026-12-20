import SwiftUI
import MhsCore

/// The colors Simple mode uses (the site's: black, dark blue, light; gold, blue, green, pink or plain accents).
extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
    static func block(_ key: String?) -> Color? { key.flatMap { Bell.blockColors[$0] }.map { Color(hex: $0) } }
}

enum Palette {
    static func background(_ theme: String) -> Color {
        switch theme { case "light": return Color(hex: 0xF4F6FB); case "dark": return Color(hex: 0x0E1B33); default: return .black }
    }
    static func foreground(_ theme: String) -> Color { theme == "light" ? Color(hex: 0x14213D) : .white }
    static func accent(_ name: String, theme: String = "black") -> Color {
        switch name {
        case "blue": return Color(hex: theme == "light" ? 0x1D4ED8 : 0x6EA8FF)
        case "green": return Color(hex: theme == "light" ? 0x15803D : 0x5EDC8A)
        case "pink": return Color(hex: theme == "light" ? 0xBE185D : 0xFF7AB8)
        case "plain": return foreground(theme)
        default: return Color(hex: theme == "light" ? 0xB45309 : 0xFFD24D) // gold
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
