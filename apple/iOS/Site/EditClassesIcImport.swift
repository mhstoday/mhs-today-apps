import Foundation
import MhsCore

/// A port of the site's public/js/icimport.js `parse` (the Android app's shared/IcImport.kt): a schedule copied
/// from Infinite Campus (Schedule page, all days) turned into color blocks. Read on the phone; nothing is sent
/// until My classes is saved.
enum EditClassesIcImport {
    private static let blocks = ["yellow", "red", "pink", "green", "orange", "purple", "silver", "blue", "advisory"]
    private static let lunches = ["A", "B", "C"]

    /// The classes found, in the order they were found.
    struct Result { let classes: [(key: String, value: SchoolClass)]; let days: Int; let warnings: [String] }

    /// "Smith, John A" -> "John A Smith"
    static func teacherName(_ s: String) -> String {
        let t = s.replacing(/\s+/, with: " ").trimmingCharacters(in: .whitespaces)
        guard let i = t.firstIndex(of: ","), i > t.startIndex else { return t }
        return "\(t[t.index(after: i)...].trimmingCharacters(in: .whitespaces)) \(t[..<i].trimmingCharacters(in: .whitespaces))"
            .trimmingCharacters(in: .whitespaces)
    }

    private static func tidy(_ line: String) -> String {
        line.replacing(/\[([^\]]*)\]\([^)]*\)/) { String($0.1) }
            .replacing(/^[\s*\-•·◦▪]+/, with: "")
            .replacing(/\s+/, with: " ")
            .trimmingCharacters(in: .whitespaces)
    }

    private final class Cur {
        let block: String
        var name = "", teacher = "", room = "", lunch = ""
        let existing: Cur?
        var checked = false
        init(_ block: String, existing: Cur? = nil) { self.block = block; self.existing = existing }
    }

    static func parse(_ text: String) -> Result {
        var order: [String] = []
        var classes: [String: Cur] = [:]
        var warnings: [String] = []
        var days = 0
        var cur: Cur?
        for raw in text.split(omittingEmptySubsequences: false, whereSeparator: { $0 == "\n" || $0 == "\r\n" || $0 == "\r" }) {
            let line = tidy(String(raw))
            if line.isEmpty { continue }
            if line.firstMatch(of: /^(?i)Day\s*:/) != nil { days += 1; cur = nil; continue }
            let period: String? = line.firstMatch(of: /^(?i)Period\s+(.+)$/).map { String($0.1) }
                ?? (line.caseInsensitiveCompare("ADV") == .orderedSame ? line : nil)
            if let period {
                var key = period.lowercased().replacing(/[^a-z]/, with: "")
                if key == "adv" { key = "advisory" }
                if blocks.contains(key) {
                    if let existing = classes[key] { cur = Cur(key, existing: existing) }
                    else { let c = Cur(key); classes[key] = c; order.append(key); cur = c }
                } else { cur = nil }
                continue
            }
            guard let c = cur else { continue }
            if line.firstMatch(of: /^(?i)\d{1,2}:\d{2}\s*[AP]\.?M\.?\s*[-–]\s*\d{1,2}:\d{2}/) != nil { continue }
            let target = c.existing ?? c
            if let f = line.wholeMatch(of: /([A-Za-z ]{2,20}):\s*(.*)/) {
                let k = f.1.trimmingCharacters(in: .whitespaces).lowercased()
                let v = f.2.trimmingCharacters(in: .whitespaces)
                if k == "teacher" && target.teacher.isEmpty { target.teacher = String(teacherName(v).prefix(60)) }
                else if k == "room" && target.room.isEmpty { target.room = String(v.prefix(20)) }
                else if k == "lunch", let m = v.firstMatch(of: /^(?i)([A-Z])\b/) {
                    let l = String(m.1).uppercased()
                    if lunches.contains(l) && target.lunch.isEmpty { target.lunch = l }
                }
                continue
            }
            // the first plain line after "Period …" is the class name
            if let existing = c.existing {
                if !c.checked {
                    c.checked = true
                    if !existing.name.isEmpty && existing.name.caseInsensitiveCompare(line) != .orderedSame && c.block != "advisory" {
                        warnings.append("\(c.block.prefix(1).uppercased() + c.block.dropFirst()) has two classes (\"\(existing.name)\" and \"\(line)\"). Kept the first one.")
                    }
                }
            } else if c.name.isEmpty { c.name = String(line.prefix(60)) }
        }
        let out: [(key: String, value: SchoolClass)] = order.compactMap { k in
            guard let c = classes[k], !c.name.isEmpty else { return nil }
            return (k, SchoolClass(name: c.name, teacher: c.teacher, room: c.room, lunch: c.lunch.isEmpty ? nil : c.lunch))
        }
        return Result(classes: out, days: days, warnings: warnings)
    }
}
