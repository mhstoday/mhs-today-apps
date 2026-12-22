import SwiftUI
import MhsCore

// Assignments (the site's classwork.js), as in the Android app's ui/site/AssignmentsScreen.kt: your to-do list,
// Google Tasks, classmates' tests and assignments for your classes, and study sessions. Built into the app.

private struct Todo: Sendable {
    let id: String, title: String, due: String?, done: Bool, block: String?, className: String?, notes: String?
    init(_ o: JSON) {
        id = o.string("id"); title = o.string("title"); due = o.str("due"); done = o.bool("done")
        block = o.str("block"); className = o.str("className"); notes = o.str("notes")
    }
}

/// A test or assignment a classmate added for a class.
private struct ClassItem: Sendable {
    let id: String, block: String, kind: String, title: String, due: String, notes: String?
    let className: String, by: String, mine: Bool, canDelete: Bool, hidden: Bool
    init(_ o: JSON) {
        id = o.string("id"); block = o.string("block"); kind = o.string("kind"); title = o.string("title"); due = o.string("due")
        notes = o.str("notes"); className = o.string("className"); by = o.string("by")
        mine = o.bool("mine"); canDelete = o.bool("canDelete"); hidden = o.bool("hidden")
    }
}

private struct Study: Sendable {
    let id: String, block: String, title: String, date: String, time: String?, place: String?, notes: String?
    let className: String, going: Int, people: [String], me: Bool, mine: Bool, canDelete: Bool, hidden: Bool
    init(_ o: JSON) {
        id = o.string("id"); block = o.string("block"); title = o.string("title"); date = o.string("date")
        time = o.str("time"); place = o.str("place"); notes = o.str("notes"); className = o.string("className")
        going = o.int("going") ?? 0; people = o.strings("people"); me = o.bool("me"); mine = o.bool("mine")
        canDelete = o.bool("canDelete"); hidden = o.bool("hidden")
    }
}

private struct GTask: Sendable { let id: String, listId: String, title: String, due: String?, notes: String?, list: String? }
private struct TaskList: Sendable { let id: String, title: String }
private struct Tasks: Sendable {
    var available = true, connected = false
    var error: String?
    var tasks: [GTask] = [], lists: [TaskList] = []
    init(available: Bool, connected: Bool, error: String?) { self.available = available; self.connected = connected; self.error = error }
    init(_ o: JSON) {
        available = o.has("available") ? o.bool("available") : true
        connected = o.bool("connected"); error = o.str("error")
        tasks = o.objs("tasks").map { GTask(id: $0.string("id"), listId: $0.string("listId"), title: $0.string("title"), due: $0.str("due"), notes: $0.str("notes"), list: $0.str("list")) }
        lists = o.objs("lists").map { TaskList(id: $0.string("id"), title: $0.string("title")) }
    }
}

private struct Classwork: Sendable {
    let classes: [String: SchoolClass], todos: [Todo], items: [ClassItem], study: [Study], tasks: Tasks?

    @MainActor
    static func load(_ f: Fetch) async throws -> Classwork {
        let classes = Bell.classes(from: try await f.obj("/api/classes"))
        let todos = try await f.arr("/api/todos").map(Todo.init)
        let items = try await f.maybe { try await f.arr("/api/classwork").map(ClassItem.init) } ?? []
        let study = try await f.maybe { try await f.arr("/api/study").map(Study.init) } ?? []
        let tasks: Tasks?
        do { tasks = Tasks(try await f.obj("/api/tasks")) }
        catch let e as Api.HttpError { tasks = e.status == 409 ? Tasks(available: true, connected: false, error: nil) : Tasks(available: true, connected: true, error: e.message) }
        catch SiteError.notSignedIn { throw SiteError.notSignedIn }
        catch { tasks = nil }
        return Classwork(classes: classes, todos: todos, items: items, study: study, tasks: tasks)
    }
}

private typealias Options = [(key: String, label: String)]

struct AssignmentsView: View {
    @Environment(\.site) private var c
    @EnvironmentObject var model: AppModel
    let go: (RootView.Screen) -> Void
    @StateObject private var loader = Loader<Classwork> { f in try await Classwork.load(f) }
    @StateObject private var actions = Actions()
    @State private var showDone = false

    var body: some View {
        let today = AssignmentsFmt.today(model.snap)
        let nextDue = AssignmentsFmt.nextSchoolDay(model.snap, today)
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
            page(d, today, nextDue)
        }
        .onChange(of: model.snap.signedIn) { _, _ in Task { await loader.reload() } }
    }

    private var reload: () async -> Void { { [loader] in await loader.reload() } }

    @ViewBuilder
    private func page(_ d: Classwork, _ today: String, _ nextDue: String) -> some View {
        let mine = Classes.blocks.filter { d.classes[$0.key] != nil }
        let classOptions: Options = mine.map { ($0.key, d.classes[$0.key]!.name) }
        PageTitle(text: "Assignments", sub: "Your to-do list, and the tests and assignments your classmates add for your classes.")
        if mine.isEmpty {
            Notice("Add your classes on My classes to see your classmates' tests and assignments.") { LinkButton("My classes") { go(.classes) } }
        }

        // ---- my to-do list
        let open = d.todos.filter { !$0.done }
        let done = d.todos.filter { $0.done }
        SiteCard {
            AssignmentsCardHead(title: "My to-do list", aside: open.isEmpty ? nil : "\(open.count) to do")
            Muted("Only you see this.", size: 13)
            AddTodo(nextDue: nextDue, classOptions: classOptions, actions: actions, reload: reload)
            if open.isEmpty {
                Muted(done.isEmpty ? "Nothing yet. Add your homework, a form to bring back, anything you need to remember." : "All done. Nice!")
            }
            ForEach(open, id: \.id) { t in TodoRow(t: t, today: today, classOptions: classOptions, actions: actions, reload: reload) }
            if !done.isEmpty {
                LinkButton(showDone ? "Hide done (\(done.count))" : "Done (\(done.count))") { showDone.toggle() }
                if showDone { ForEach(done, id: \.id) { t in TodoRow(t: t, today: today, classOptions: classOptions, actions: actions, reload: reload) } }
            }
        }

        // ---- Google Tasks
        if let tasks = d.tasks, tasks.available {
            SiteCard(title: "Google Tasks") {
                if !tasks.connected {
                    Muted("Connect Google Tasks on mhstoday.com (Assignments → Connect): Google's sign-in for it only works in a browser. Once connected, your tasks show here.")
                } else if let e = tasks.error {
                    Notice(e, error: true)
                } else {
                    AddTask(tasks: tasks, nextDue: nextDue, actions: actions, reload: reload)
                    if tasks.tasks.isEmpty { Muted("Nothing to do. Nice!") }
                    ForEach(tasks.tasks, id: \.id) { t in taskRow(t, tasks, today) }
                    AssignmentsConfirmLink(label: "Disconnect Google Tasks",
                                           question: "Disconnect Google Tasks? Your tasks stay in Google; MHS Today just stops showing them.",
                                           yes: "Disconnect") {
                        actions.run("Google Tasks disconnected", then: reload) { try await Site.send("DELETE", "/api/tasks/connection") }
                    }
                }
            }
        }

        // ---- tests & assignments for my classes
        if !mine.isEmpty {
            SiteCard(title: "Tests & assignments") {
                Muted("For your classes, added by classmates. Everyone in the class sees them.", size: 13)
                AddClassItem(
                    options: mine.map { b in
                        let k = d.classes[b.key]!
                        return (b.key, "\(k.name) (\(b.label))" + (k.teacher.isEmpty ? " – add the teacher first" : ""))
                    },
                    allowed: mine.filter { !(d.classes[$0.key]?.teacher.isEmpty ?? true) }.map(\.key),
                    nextDue: nextDue, actions: actions, reload: reload)
                if d.items.isEmpty { Muted("Nothing yet. When you hear about a test or assignment, add it so your class knows.") }
                ForEach(d.items, id: \.id) { i in ClassItemRow(i: i, today: today, todos: d.todos, actions: actions, reload: reload) }
            }
        }

        // ---- study sessions
        if !mine.isEmpty {
            SiteCard(title: "Study sessions") {
                AddStudy(options: mine.map { ($0.key, "\(d.classes[$0.key]!.name) (\($0.label))") }, today: today, actions: actions, reload: reload)
                if d.study.isEmpty { Muted("No study sessions planned yet.") }
                ForEach(d.study, id: \.id) { s in studyRow(s, today) }
            }
        }
    }

    @ViewBuilder
    private func taskRow(_ t: GTask, _ tasks: Tasks, _ today: String) -> some View {
        let overdue = t.due.map { $0 < today } ?? false
        let meta = [t.due.map { $0 < today ? "Overdue · \(AssignmentsFmt.relativeDay($0, today))" : AssignmentsFmt.due($0, today) },
                    tasks.lists.count > 1 ? t.list : nil].compactMap { $0 }
        HStack(alignment: .center, spacing: 6) {
            AssignmentsCheckbox(on: false, enabled: !actions.busy) { _ in
                actions.run("Done!", then: reload) { try await Site.send("PUT", "/api/tasks/\(enc(t.listId))/\(enc(t.id))", ["done": true]) }
            }
            VStack(alignment: .leading, spacing: 1) {
                Strong(t.title, size: 15)
                if !meta.isEmpty { Text(meta.joined(separator: " · ")).font(.system(size: 13)).foregroundStyle(overdue ? c.danger : c.muted) }
                if let n = t.notes { AssignmentsSmall(text: n) }
            }
            Spacer(minLength: 0)
        }
    }

    @ViewBuilder
    private func studyRow(_ s: Study, _ today: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                Strong(s.title, size: 15)
                if s.hidden { Badge(text: "Hidden (reported)", bg: c.danger, fg: c.card) }
            }
            HStack(spacing: 6) {
                Dot(color: Classes.blockInfo(s.block)?.color)
                AssignmentsSmall(text: s.className + " · " + AssignmentsFmt.relativeDay(s.date, today)
                                 + (s.time.map { " · \(AssignmentsFmt.time($0))" } ?? "") + (s.place.map { " · \($0)" } ?? ""))
            }
            if let n = s.notes { AssignmentsSmall(text: n) }
            Muted("\(s.going) going: \(s.people.joined(separator: ", "))", size: 13)
            FlowRow {
                if s.me {
                    SecondaryButton("Not going", enabled: !actions.busy) { actions.run(then: reload) { try await Site.send("POST", "/api/study/\(s.id)/going", ["on": false]) } }
                } else {
                    SmallButton("I'm going", enabled: !actions.busy) { actions.run(then: reload) { try await Site.send("POST", "/api/study/\(s.id)/going", ["on": true]) } }
                }
                if s.canDelete { DeleteLink(question: "Delete \"\(s.title)\"?", actions: actions, reload: reload) { try await Site.send("DELETE", "/api/study/\(s.id)") } }
                if !s.mine { ReportLink(kind: "study", id: s.id, what: "the study session \"\(s.title)\"", actions: actions) }
            }.padding(.top, 2)
        }
        .padding(.vertical, 4)
    }
}

/// Text in the page's color at 14 (Small in SiteUi.kt).
struct AssignmentsSmall: View {
    @Environment(\.site) private var c
    let text: String
    var body: some View { Text(text).font(.system(size: 14)).foregroundStyle(c.text).fixedSize(horizontal: false, vertical: true) }
}

private func orNull(_ s: String) -> Any { s.isEmpty ? NSNull() : s }

// MARK: the to-do list

private struct AddTodo: View {
    let nextDue: String
    let classOptions: Options
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var title = ""
    @State private var due: String?
    @State private var block = ""

    var body: some View {
        let dueBinding = Binding<String>(get: { due ?? nextDue }, set: { due = $0 })
        VStack(alignment: .leading, spacing: 8) {
            AssignmentsText(label: "Add a to-do", text: $title)
            HStack(alignment: .bottom, spacing: 8) {
                AssignmentsDateField(label: "Due", ymd: dueBinding, optional: true)
                if !classOptions.isEmpty { Choice(label: "Class", options: [("", "No class")] + classOptions, value: $block).frame(maxWidth: .infinity) }
            }
            SmallButton("Add", enabled: !title.trimmingCharacters(in: .whitespaces).isEmpty && !actions.busy) {
                let body: JSON = ["title": title, "due": orNull(dueBinding.wrappedValue), "block": orNull(block)]
                actions.run(then: { title = ""; due = nil; await reload() }) { try await Site.send("POST", "/api/todos", body) }
            }
        }.padding(.vertical, 4)
    }
}

private struct TodoRow: View {
    @Environment(\.site) private var c
    let t: Todo, today: String, classOptions: Options
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var edit = false
    @State private var title = ""
    @State private var due = ""
    @State private var block = ""
    @State private var notes = ""

    var body: some View {
        let overdue = t.due.map { $0 < today && !t.done } ?? false
        let meta = [t.due.map { $0 < today && !t.done ? "Overdue · \(AssignmentsFmt.relativeDay($0, today))" : AssignmentsFmt.due($0, today) },
                    t.className].compactMap { $0 }
        HStack(alignment: .center, spacing: 6) {
            AssignmentsCheckbox(on: t.done, enabled: !actions.busy) { on in
                actions.run(on ? "Done!" : nil, then: reload) { try await Site.send("PUT", "/api/todos/\(t.id)", ["done": on]) }
            }
            VStack(alignment: .leading, spacing: 1) {
                Text(t.title).font(.system(size: 15)).foregroundStyle(t.done ? c.muted : c.text).strikethrough(t.done)
                    .fixedSize(horizontal: false, vertical: true)
                if !meta.isEmpty { Text(meta.joined(separator: " · ")).font(.system(size: 13)).foregroundStyle(overdue ? c.danger : c.muted) }
                if let n = t.notes { AssignmentsSmall(text: n) }
            }
            Spacer(minLength: 0)
            if !t.done {
                LinkButton("Edit") { title = t.title; due = t.due ?? ""; block = t.block ?? ""; notes = t.notes ?? ""; edit = true }
            }
            DeleteLink(question: nil, actions: actions, reload: reload) { try await Site.send("DELETE", "/api/todos/\(t.id)") }
        }
        .sheet(isPresented: $edit) {
            AssignmentsFormSheet(title: "Edit to-do", busy: actions.busy, onCancel: { edit = false }, onSave: save) {
                AssignmentsText(label: "What", text: $title)
                AssignmentsDateField(label: "Due (optional)", ymd: $due, optional: true)
                Choice(label: "Class (optional)", options: [("", "No class")] + classOptions, value: $block)
                AssignmentsText(label: "Notes (optional)", text: $notes, max: 300, lines: 3)
            }
            .environment(\.site, c)
        }
    }

    private func save() {
        let body: JSON = ["title": title, "due": orNull(due), "block": orNull(block), "notes": notes]
        actions.run("Saved", then: { edit = false; await reload() }) { try await Site.send("PUT", "/api/todos/\(t.id)", body) }
    }
}

// MARK: Google Tasks

private struct AddTask: View {
    let tasks: Tasks, nextDue: String
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var title = ""
    @State private var due: String?
    @State private var list: String?

    var body: some View {
        let dueBinding = Binding<String>(get: { due ?? nextDue }, set: { due = $0 })
        let listBinding = Binding<String>(get: { list ?? tasks.lists.first?.id ?? "" }, set: { list = $0 })
        VStack(alignment: .leading, spacing: 8) {
            AssignmentsText(label: "Add to Google Tasks", text: $title)
            HStack(alignment: .bottom, spacing: 8) {
                AssignmentsDateField(label: "Due", ymd: dueBinding, optional: true)
                if tasks.lists.count > 1 { Choice(label: "List", options: tasks.lists.map { ($0.id, $0.title) }, value: listBinding).frame(maxWidth: .infinity) }
            }
            SmallButton("Add", enabled: !title.trimmingCharacters(in: .whitespaces).isEmpty && !actions.busy) {
                let body: JSON = ["title": title, "due": orNull(dueBinding.wrappedValue), "notes": "", "listId": orNull(listBinding.wrappedValue)]
                actions.run("Added to Google Tasks", then: { title = ""; due = nil; await reload() }) { try await Site.send("POST", "/api/tasks", body) }
            }
        }.padding(.vertical, 4)
    }
}

// MARK: tests & assignments

private struct AddClassItem: View {
    let options: Options, allowed: [String], nextDue: String
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var open = false
    @State private var block: String?
    @State private var kind = "test"
    @State private var title = ""
    @State private var due: String?
    @State private var notes = ""

    var body: some View {
        if !open {
            SecondaryButton("+ Add a test or assignment") { open = true }.padding(.vertical, 4)
        } else {
            let blockBinding = Binding<String>(get: { block ?? allowed.first ?? "" }, set: { block = $0 })
            let dueBinding = Binding<String>(get: { due ?? nextDue }, set: { due = $0 })
            VStack(alignment: .leading, spacing: 8) {
                Choice(label: "Class", options: options.filter { allowed.contains($0.key) }, value: blockBinding)
                if allowed.count < options.count { Muted("To add things for a class, its teacher must be on My classes.", size: 13) }
                HStack(alignment: .bottom, spacing: 8) {
                    Choice(label: "What", options: AssignmentsFmt.kinds, value: $kind).frame(maxWidth: .infinity)
                    AssignmentsDateField(label: "Due", ymd: dueBinding)
                }
                AssignmentsText(label: "Title", text: $title, max: 100)
                AssignmentsText(label: "Notes (optional)", text: $notes, max: 300)
                FlowRow {
                    SmallButton("Add for the class", enabled: !title.trimmingCharacters(in: .whitespaces).isEmpty && !blockBinding.wrappedValue.isEmpty
                                && !dueBinding.wrappedValue.isEmpty && !actions.busy) {
                        let body: JSON = ["block": blockBinding.wrappedValue, "kind": kind, "title": title, "due": dueBinding.wrappedValue, "notes": notes]
                        actions.run("Added. Your classmates can see it now.", then: { title = ""; notes = ""; due = nil; open = false; await reload() }) {
                            try await Site.send("POST", "/api/classwork", body)
                        }
                    }
                    LinkButton("Cancel") { open = false }
                }
            }.padding(.vertical, 4)
        }
    }
}

private struct ClassItemRow: View {
    @Environment(\.site) private var c
    let i: ClassItem, today: String, todos: [Todo]
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var edit = false
    @State private var kind = ""
    @State private var due = ""
    @State private var title = ""
    @State private var notes = ""

    var body: some View {
        let label = AssignmentsFmt.kindLabel(i.kind) ?? i.kind
        let todoTitle = "\(label): \(i.title)"
        let onList = todos.contains { !$0.done && $0.due == i.due && $0.title.caseInsensitiveCompare(todoTitle) == .orderedSame }
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                AssignmentsKindBadge(kind: i.kind, text: label)
                if i.hidden { Badge(text: "Hidden (reported)", bg: c.danger, fg: c.card) }
            }
            Strong(i.title, size: 15)
            HStack(spacing: 6) {
                Dot(color: Classes.blockInfo(i.block)?.color)
                Text("\(i.className) · \(AssignmentsFmt.due(i.due, today))").font(.system(size: 14)).foregroundStyle(i.due < today ? c.muted : c.text)
            }
            if let n = i.notes { AssignmentsSmall(text: n) }
            Muted("added by \(i.by)", size: 13)
            FlowRow(spacing: 4) {
                if onList { Muted("On my list ✓", size: 13).padding(6) }
                else {
                    LinkButton("Add to my list") {
                        if actions.busy { return }
                        let body: JSON = ["title": todoTitle, "due": i.due, "block": i.block, "notes": i.notes ?? ""]
                        actions.run("Added to your to-do list", then: reload) { try await Site.send("POST", "/api/todos", body) }
                    }
                }
                if i.canDelete {
                    LinkButton("Edit") { kind = i.kind; due = i.due; title = i.title; notes = i.notes ?? ""; edit = true }
                    DeleteLink(question: "Delete \"\(i.title)\" for everyone in the class?", actions: actions, reload: reload) {
                        try await Site.send("DELETE", "/api/classwork/\(i.id)")
                    }
                }
                if !i.mine { ReportLink(kind: "classwork", id: i.id, what: "\"\(i.title)\"", actions: actions) }
            }
        }
        .padding(.vertical, 4)
        .sheet(isPresented: $edit) {
            AssignmentsFormSheet(title: "Edit \"\(i.title)\"", busy: actions.busy, onCancel: { edit = false }, onSave: save) {
                Choice(label: "What", options: AssignmentsFmt.kinds, value: $kind)
                AssignmentsDateField(label: "Due", ymd: $due)
                AssignmentsText(label: "Title", text: $title, max: 100)
                AssignmentsText(label: "Notes (optional)", text: $notes, max: 300, lines: 3)
            }
            .environment(\.site, c)
        }
    }

    private func save() {
        let body: JSON = ["kind": kind, "due": due, "title": title, "notes": notes]
        actions.run("Updated for everyone in the class", then: { edit = false; await reload() }) { try await Site.send("PUT", "/api/classwork/\(i.id)", body) }
    }
}

// MARK: study sessions

private struct AddStudy: View {
    let options: Options, today: String
    @ObservedObject var actions: Actions
    let reload: () async -> Void
    @State private var open = false
    @State private var block: String?
    @State private var title = ""
    @State private var date: String?
    @State private var time = ""
    @State private var place = ""
    @State private var notes = ""

    var body: some View {
        if !open {
            SecondaryButton("+ Plan a study session") { open = true }.padding(.vertical, 4)
        } else {
            let blockBinding = Binding<String>(get: { block ?? options.first?.key ?? "" }, set: { block = $0 })
            let dateBinding = Binding<String>(get: { date ?? today }, set: { date = $0 })
            VStack(alignment: .leading, spacing: 8) {
                Choice(label: "Class", options: options, value: blockBinding)
                AssignmentsText(label: "What (e.g. Unit 3 review)", text: $title, max: 80)
                HStack(alignment: .bottom, spacing: 8) {
                    AssignmentsDateField(label: "Day", ymd: dateBinding)
                    AssignmentsTimeField(label: "Time", hhmm: $time)
                }
                AssignmentsText(label: "Where (optional)", text: $place, max: 80)
                AssignmentsText(label: "Notes (optional)", text: $notes, max: 300)
                FlowRow {
                    SmallButton("Plan it", enabled: !title.trimmingCharacters(in: .whitespaces).isEmpty && !dateBinding.wrappedValue.isEmpty && !actions.busy) {
                        let body: JSON = ["block": blockBinding.wrappedValue, "title": title, "date": dateBinding.wrappedValue, "time": time, "place": place, "notes": notes]
                        actions.run("Study session planned. Classmates can see it now.", then: { title = ""; place = ""; notes = ""; open = false; await reload() }) {
                            try await Site.send("POST", "/api/study", body)
                        }
                    }
                    LinkButton("Cancel") { open = false }
                }
            }.padding(.vertical, 4)
        }
    }
}
