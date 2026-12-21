import SwiftUI
import MhsCore

/// My classes, as cards: each color block with its class, teacher, room, lunch and where it meets (A1, C1, ...).
/// Classes are entered on mhstoday.com (or in the Android app); this page shows them.
struct ClassesView: View {
    @Environment(\.site) private var c
    @Environment(\.openURL) private var openURL
    @EnvironmentObject var model: AppModel
    let go: (RootView.Screen) -> Void

    var body: some View {
        let classes = model.snap.classes
        SitePage {
            PageTitle(text: "My classes", sub: "Each class belongs to a color block. The day letter decides which hour it meets in.")
            if !model.snap.signedIn {
                SiteCard {
                    Text("Sign in to see this").font(.system(size: 18, weight: .bold)).foregroundStyle(c.text)
                    Muted("Your classes are on your MHS Today account.")
                    SmallButton("Sign in") { go(.account) }.padding(.top, 2)
                }
            } else {
                SiteCard(title: "Classes") {
                    if classes.isEmpty { Muted("No classes yet. Add them on mhstoday.com (My classes, or Fill in from Infinite Campus). They show up here.") }
                    ForEach(Classes.blocks, id: \.key) { b in
                        VStack(alignment: .leading, spacing: 3) {
                            HStack(spacing: 8) {
                                Text(b.label).font(.system(size: 13, weight: .bold)).foregroundStyle(Color(hex: b.ink))
                                    .padding(.horizontal, 10).padding(.vertical, 2).background(Color(hex: b.color), in: Capsule())
                                Muted(Classes.meetings(b.key).joined(separator: " · "), size: 12)
                            }
                            if let k = classes[b.key] {
                                Strong(k.name + (k.room.isEmpty ? "" : " · Rm \(k.room)"), size: 15)
                                let sub = [k.teacher.isEmpty ? nil : k.teacher, k.lunch.map { "\($0) Lunch" }].compactMap { $0 }.joined(separator: " · ")
                                if !sub.isEmpty { Muted(sub, size: 13) }
                            } else { Muted("Not set", size: 13) }
                        }
                        .padding(.vertical, 4).frame(maxWidth: .infinity, alignment: .leading)
                        Rectangle().fill(c.border).frame(height: 1)
                    }
                    Strong("Advisory", size: 15)
                    if let a = classes[Bell.advisoryKey] {
                        Muted([a.name == "Advisory" ? nil : a.name, a.teacher.isEmpty ? nil : a.teacher, a.room.isEmpty ? nil : "Rm \(a.room)"].compactMap { $0 }.joined(separator: " · ").ifEmpty("Set"), size: 13)
                    } else { Muted("Not set", size: 13) }
                    FlowRow {
                        SecondaryButton("Edit on mhstoday.com ↗") { if let u = URL(string: Api.base + "/schedule.html") { openURL(u) } }
                        LinkButton(model.syncing ? "Updating…" : "Update now") { Task { await model.refreshAll() } }
                    }.padding(.top, 6)
                }
            }
        }
    }
}

private extension String {
    func ifEmpty(_ other: String) -> String { isEmpty ? other : self }
}
