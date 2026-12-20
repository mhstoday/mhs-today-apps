import Foundation

/// More of public/js/bellSchedule.js, for the app's pages: block names and whether two people share a class.
public enum Classes {
    public struct Block: Sendable { public let key: String, label: String; public let color: UInt32, ink: UInt32 }
    public static let blocks: [Block] = [
        Block(key: "yellow", label: "Yellow", color: 0xFFE14D, ink: 0x1F1F1F), Block(key: "red", label: "Red", color: 0xC62828, ink: 0xFFFFFF),
        Block(key: "pink", label: "Pink", color: 0xC2189B, ink: 0xFFFFFF), Block(key: "green", label: "Green", color: 0x15803D, ink: 0xFFFFFF),
        Block(key: "orange", label: "Orange", color: 0xC2410C, ink: 0xFFFFFF), Block(key: "purple", label: "Purple", color: 0xC7A6FF, ink: 0x1F1F1F),
        Block(key: "silver", label: "Silver", color: 0x6B7280, ink: 0xFFFFFF), Block(key: "blue", label: "Blue", color: 0x2F6FBF, ink: 0xFFFFFF),
    ]
    public static func blockInfo(_ key: String?) -> Block? { blocks.first { $0.key == key } }

    /// Where a block meets: A1, C1, D1...
    public static func meetings(_ key: String) -> [String] {
        var out: [String] = []
        for letter in ["A", "B", "C", "D"] {
            for (i, k) in Bell.rotation[Character(letter)]!.enumerated() where k == key { out.append("\(letter)\(i + 1)") }
        }
        return out
    }
}
