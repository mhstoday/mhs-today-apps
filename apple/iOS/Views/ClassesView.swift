import SwiftUI
import MhsCore

/// Your classes by color block, with the teacher, room, lunch and where each block meets (A1, C1, ...).
struct ClassesView: View {
    @EnvironmentObject var model: AppModel

    var body: some View {
        NavigationStack {
            Group {
                if !model.snap.signedIn {
                    ContentUnavailableView("Sign in for your classes", systemImage: "person.crop.circle.badge.questionmark",
                                           description: Text("Open Settings to sign in. Until then the app shows the school's bell schedule."))
                } else if model.snap.classes.isEmpty {
                    ContentUnavailableView("No classes yet", systemImage: "books.vertical",
                                           description: Text("Add your classes on mhstoday.com (My classes, or Fill in from Infinite Campus). They show up here."))
                } else {
                    List {
                        ForEach(Classes.blocks, id: \.key) { b in
                            if let c = model.snap.classes[b.key] {
                                HStack(spacing: 12) {
                                    RoundedRectangle(cornerRadius: 4).fill(Color(hex: b.color)).frame(width: 8, height: 44)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(c.name).font(.headline)
                                        Text([c.teacher, c.room.isEmpty ? "" : "Room \(c.room)", c.lunch.map { "\($0) lunch" } ?? ""]
                                            .filter { !$0.isEmpty }.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary)
                                        Text("\(b.label) block · \(Classes.meetings(b.key).joined(separator: ", "))").font(.footnote).foregroundStyle(.secondary)
                                    }
                                }
                            }
                        }
                        if let adv = model.snap.classes[Bell.advisoryKey] {
                            Label(adv.name, systemImage: "person.3").font(.headline)
                        }
                    }
                }
            }
            .navigationTitle("Classes")
            .refreshable { await model.refreshAll() }
        }
    }
}
