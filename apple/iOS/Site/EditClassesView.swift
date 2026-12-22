import SwiftUI
import MhsCore

/// Editing My classes (schedule.js, the Android app's ClassesScreen): one row per color block plus Advisory,
/// Fill in from Infinite Campus, and where each block lands on Days A–D. Saved with PUT /api/classes.
struct EditClassesView: View {
    let go: (RootView.Screen) -> Void
    let back: () -> Void
    var body: some View { EditClassesPage(go: go, back: back) }
}

/// The page itself; Profile shows it too (as its "My classes" section), with its name and section chips on top.
struct EditClassesPage: View {
    @Environment(\.site) private var c
    @EnvironmentObject private var model: AppModel
    let go: (RootView.Screen) -> Void
    /// after a save (the My classes page goes back; inside Profile it stays)
    var back: (() -> Void)? = nil
    /// shown inside Profile: its name and section chips on top
    var header: AnyView? = nil

    @StateObject private var loader = Loader<EditClassesData> { f in
        let me = try await f.obj("/api/me").obj("user")
        return EditClassesData(teacher: me?.string("role") == "teacher", classes: Bell.classes(from: try await f.obj("/api/classes")))
    }
    @StateObject private var actions = Actions()
    @State private var rows: [String: EditClassesRow] = [:]
    @State private var dirty = false
    @State private var filled = false
    @State private var clearing = false

    private static let lunchBlocks: [String] = {
        var out: [String] = []
        for l in "ABCD" { if let k = Bell.rotation[l]?[Bell.lunchHour - 1], !out.contains(k) { out.append(k) } }
        return out
    }()
    private static let lunchOptions: [(key: String, label: String)] = [(key: "", label: "Lunch?")] + Bell.lunchNames.map { (key: $0, label: "\($0) Lunch") }
    private static let keys = Classes.blocks.map(\.key) + [Bell.advisoryKey]

    var body: some View {
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
            if let header { header }
            if filled { content(d) }
        }
        .onReceive(loader.$value) { d in
            guard let d, !dirty else { return }
            rows = d.classes.mapValues(EditClassesRow.init)
            filled = true
        }
        .alert("Clear every class? (Nothing is saved until you press Save.)", isPresented: $clearing) {
            Button("Clear", role: .destructive) { rows = [:]; dirty = true }
            Button("Cancel", role: .cancel) {}
        }
    }

    @ViewBuilder private func content(_ d: EditClassesData) -> some View {
        let teacher = d.teacher
        let sub = teacher ? "Type each class you teach next to the color block it meets in; the day letter decides which hour that is. Leave prep periods blank."
            : "Each class belongs to a color block. Enter each class once, and the day letter decides which hour it meets in."
        if header == nil { PageTitle(text: "My classes", sub: sub) }
        else { Muted(sub).frame(maxWidth: 720, alignment: .leading).frame(maxWidth: .infinity, alignment: .leading) }
        if !teacher {
            EditClassesImportCard(startOpen: d.classes.isEmpty) { found in
                for (k, v) in found { rows[k] = EditClassesRow(v) }
                dirty = true
                actions.say("Filled in. Check your classes, then press Save.")
            }
        }
        SiteCard(title: "Classes") {
            ForEach(Classes.blocks, id: \.key) { b in
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 8) {
                        Text(b.label).font(.system(size: 13, weight: .bold)).foregroundStyle(Color(hex: b.ink))
                            .padding(.horizontal, 10).padding(.vertical, 2).background(Color(hex: b.color), in: Capsule())
                        Muted(Classes.meetings(b.key).joined(separator: " · "), size: 12)
                    }
                    Field(label: teacher ? "Class you teach" : "Class name", text: field(b.key, \.name, 60))
                    if !teacher {
                        HStack(spacing: 6) {
                            Field(label: "Teacher", text: field(b.key, \.teacher, 60)).frame(maxWidth: .infinity)
                            Field(label: "Room", text: field(b.key, \.room, 20)).frame(width: 110)
                        }
                    }
                    if Self.lunchBlocks.contains(b.key) {
                        Choice(label: "Lunch", options: Self.lunchOptions, value: field(b.key, \.lunch, 1))
                    }
                }
                .padding(.vertical, 4)
                Divider1()
            }
            Strong("Advisory", size: 15)
            Field(label: "Advisory (optional name)", text: field(Bell.advisoryKey, \.name, 60))
            if !teacher {
                HStack(spacing: 6) {
                    Field(label: "Teacher", text: field(Bell.advisoryKey, \.teacher, 60)).frame(maxWidth: .infinity)
                    Field(label: "Room", text: field(Bell.advisoryKey, \.room, 20)).frame(width: 110)
                }
            }
            Muted("Lunch is part of Hour \(Bell.lunchHour), so set it on the class you have then: \(lunchText).", size: 13).padding(.top, 6)
            FlowRow {
                SmallButton(dirty ? "Save schedule" : "Saved", enabled: dirty && !actions.busy) { save(teacher) }
                SecondaryButton("Clear all") { clearing = true }
            }.padding(.top, 6)
            if dirty { Text("Unsaved changes").font(.system(size: 13)).foregroundStyle(c.warnText) }
        }
        rotation
    }

    private var lunchText: String {
        Self.lunchBlocks.map { k in
            let days = "ABCD".filter { Bell.rotation[$0]?[Bell.lunchHour - 1] == k }.map { "Day \($0)" }.joined(separator: ", ")
            return "\(Classes.blockInfo(k)?.label ?? k) (\(days))"
        }.joined(separator: " and ")
    }

    /// One field of one row, cut to `max` characters, marking the form changed.
    private func field(_ key: String, _ path: WritableKeyPath<EditClassesRow, String>, _ max: Int) -> Binding<String> {
        Binding(get: { rows[key]?[keyPath: path] ?? "" }, set: { v in
            var r = rows[key] ?? EditClassesRow()
            r[keyPath: path] = String(v.prefix(max))
            rows[key] = r
            dirty = true
        })
    }

    private func save(_ teacher: Bool) {
        var out = JSON()
        for k in Self.keys {
            guard let r = rows[k] else { continue }
            let blank = r.name.trimmingCharacters(in: .whitespaces).isEmpty
            if blank && !(k == Bell.advisoryKey && (!r.teacher.trimmingCharacters(in: .whitespaces).isEmpty || !r.room.trimmingCharacters(in: .whitespaces).isEmpty)) { continue }
            var o: JSON = ["name": r.name]
            if !teacher { o["teacher"] = r.teacher; o["room"] = r.room }
            if Self.lunchBlocks.contains(k) { o["lunch"] = r.lunch }
            out[k] = o
        }
        let body = out
        actions.run("Schedule saved") {
            let saved = try await Site.send("PUT", "/api/classes", body) as? JSON ?? [:]
            // (the demo sends nothing and gets nothing back: keep what was typed)
            if !Demo.on { rows = Bell.classes(from: saved).mapValues(EditClassesRow.init) }
            dirty = false
            await model.refreshAll() // Today, Simple mode and the widgets follow at once
            back?()
        }
    }

    // MARK: Rotation

    private var rotation: some View {
        let snap = model.snap
        let todayLetter: Character? = snap.calendar.flatMap { $0.dayInfo(SimpleMode.schoolNow(tz: $0.tz, offsetMs: snap.offsetMs).date).dayLetter }
        let periods = Bell(calendar: snap.calendar).periods("daily")
        let letters: [Character] = ["A", "B", "C", "D"]
        return SiteCard(title: "Rotation") {
            HStack(spacing: 0) {
                Muted("Hour", size: 12).frame(width: 58, alignment: .leading)
                ForEach(letters, id: \.self) { l in
                    Text("Day \(String(l))").font(.system(size: 12, weight: l == todayLetter ? .bold : .regular))
                        .foregroundStyle(l == todayLetter ? c.primary : c.muted).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            ForEach(1...6, id: \.self) { hour in
                HStack(alignment: .top, spacing: 0) {
                    VStack(alignment: .leading, spacing: 0) {
                        Text("Hour \(hour)").font(.system(size: 14)).foregroundStyle(c.text)
                        if let p = periods.first(where: { $0.hour == hour }) { Muted(Bell.formatTime(p.start), size: 11) }
                    }.frame(width: 58, alignment: .leading)
                    ForEach(letters, id: \.self) { l in
                        if let k = Bell.rotation[l]?[hour - 1], let b = Classes.blockInfo(k) {
                            let r = rows[k] ?? EditClassesRow()
                            let name = r.name.trimmingCharacters(in: .whitespaces)
                            VStack(alignment: .leading, spacing: 0) {
                                Text(name.isEmpty ? b.label : name).font(.system(size: 11, weight: .bold)).lineLimit(2).minimumScaleFactor(0.8)
                                if hour == Bell.lunchHour && !r.lunch.isEmpty { Text("\(r.lunch) Lunch").font(.system(size: 10)) }
                            }
                            .foregroundStyle(Color(hex: b.ink))
                            .padding(3).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                            .background(Color(hex: b.color), in: RoundedRectangle(cornerRadius: 4))
                            .padding(1)
                        }
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.vertical, 1)
            }
        }
    }
}

struct EditClassesData {
    let teacher: Bool
    let classes: [String: SchoolClass]
}

/// One row of the form: what's typed for a block.
struct EditClassesRow {
    var name = "", teacher = "", room = "", lunch = ""
    init() {}
    init(_ c: SchoolClass) { name = c.name; teacher = c.teacher; room = c.room; lunch = c.lunch ?? "" }
}

/// Fill in from Infinite Campus: paste the Schedule page, check what was found, then use it.
private struct EditClassesImportCard: View {
    @Environment(\.site) private var c
    let use: ([(key: String, value: SchoolClass)]) -> Void
    @State private var open: Bool
    @State private var text = ""
    @State private var found: EditClassesIcImport.Result?

    init(startOpen: Bool, use: @escaping ([(key: String, value: SchoolClass)]) -> Void) {
        self.use = use
        _open = State(initialValue: startOpen)
    }

    var body: some View {
        SiteCard(title: "Fill in from Infinite Campus", asideLabel: open ? "Close" : "Open", aside: { open.toggle() }) {
            if open {
                Muted("In Infinite Campus (Campus Student), open Schedule, select the whole page and copy it. Paste it here. It's read on your phone; nothing is sent until you save.", size: 13)
                Field(label: "Schedule copied from Infinite Campus", text: Binding(get: { text }, set: { text = String($0.prefix(20_000)); found = nil }), lines: 4)
                SecondaryButton("Read my schedule", enabled: !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) { found = EditClassesIcImport.parse(text) }
                if let r = found {
                    if r.classes.isEmpty {
                        Notice("Couldn't find any classes. Copy the whole Schedule page (it has lines like \"Period Yellow\") and try again.", error: true)
                    } else {
                        Text("Found \(r.classes.count) class\(r.classes.count == 1 ? "" : "es"):").font(.system(size: 14)).foregroundStyle(c.text)
                        ForEach(r.classes, id: \.key) { e in
                            let k = e.key, v = e.value
                            HStack(spacing: 6) {
                                Dot(color: Classes.blockInfo(k)?.color)
                                Text(v.name + [v.teacher.isEmpty ? nil : v.teacher, v.room.isEmpty ? nil : "Rm \(v.room)", v.lunch.map { "\($0) Lunch" }]
                                    .compactMap { $0 }.map { " · \($0)" }.joined())
                                    .font(.system(size: 14)).foregroundStyle(c.text)
                            }
                        }
                        ForEach(r.warnings, id: \.self) { w in Notice(w) }
                        Muted("Classes you already entered for other colors are kept. Check everything, then press Save.", size: 13)
                        SmallButton("Fill in these classes") { use(r.classes); open = false; text = ""; found = nil }
                    }
                }
            }
        }
    }
}
