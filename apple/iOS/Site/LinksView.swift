import SwiftUI
import MhsCore

// Links (links.js), as in the Android app's LinksScreen.kt: tools, then the important links by category, and
// suggesting a tool. The links are other websites: they open in the app's own web viewer, not in Safari.

private struct LinksItem { let title: String, url: String, description: String }
private struct LinksData { let signedIn: Bool; let admin: Bool; let tools: [LinksItem]; let links: [(category: String, items: [LinksItem])] }

struct LinksView: View {
    @Environment(\.site) private var c
    @EnvironmentObject var model: AppModel
    let go: (RootView.Screen) -> Void

    @StateObject private var loader = Loader<LinksData> { f in
        let tools = try await f.arr("/api/tools").map { LinksItem(title: $0.string("name"), url: $0.string("url"), description: $0.string("description")) }
        let links = try await f.arr("/api/links")
        let signedIn = Demo.on || MhsEnv.repo.token != nil
        let me = signedIn ? try await f.maybe { try await f.obj("/api/me").obj("user") } ?? nil : nil
        var grouped: [(category: String, items: [LinksItem])] = []
        for l in links {
            let item = LinksItem(title: l.string("title"), url: l.string("url"), description: l.string("description"))
            let cat = l.string("category")
            if let i = grouped.firstIndex(where: { $0.category == cat }) { grouped[i].items.append(item) } else { grouped.append((cat, [item])) }
        }
        return LinksData(signedIn: me != nil, admin: me?.bool("admin") == true, tools: tools, links: grouped)
    }
    @StateObject private var actions = Actions()
    @State private var name = ""
    @State private var url = ""
    @State private var description = ""

    var body: some View {
        LoadedPage(loader: loader, actions: actions, onSignIn: { go(.account) }) { d in
            PageTitle(text: "Links", sub: "Tools and important school links")
            SiteCard(title: "Tools") {
                if d.tools.isEmpty {
                    Muted(d.admin ? "No tools yet. Add some on the Admin page at mhstoday.com." : "No tools yet. Suggest one below!")
                }
                ForEach(Array(d.tools.enumerated()), id: \.offset) { _, t in tile(t) }
            }
            ForEach(Array(d.links.enumerated()), id: \.offset) { _, g in
                SiteCard(title: g.category) { ForEach(Array(g.items.enumerated()), id: \.offset) { _, l in tile(l) } }
            }
            if d.signedIn { suggestCard }
        }
        .onChange(of: model.snap.signedIn) { Task { await loader.reload() } }
    }

    private func open(_ s: String) {
        guard let u = URL(string: s.trimmingCharacters(in: .whitespaces)), ["http", "https"].contains(u.scheme?.lowercased() ?? "") else {
            actions.say("That link can't be opened"); return
        }
        model.webPage = WebPage(url: u)
    }

    private func tile(_ l: LinksItem) -> some View {
        let host = URL(string: l.url)?.host.map { $0.hasPrefix("www.") ? String($0.dropFirst(4)) : $0 }
        let sub = l.description.isEmpty ? (host ?? "") : l.description
        return Button { open(l.url) } label: {
            VStack(alignment: .leading, spacing: 2) {
                Text(l.title).font(.system(size: 15, weight: .bold)).foregroundStyle(l.url.isEmpty ? c.text : c.link)
                    .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                if !sub.isEmpty { Muted(sub, size: 13).multilineTextAlignment(.leading) }
                if l.url.isEmpty { Badge(text: "Coming soon", bg: c.border, fg: c.text).padding(.top, 2) }
            }
            .padding(.horizontal, 12).padding(.vertical, 10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(c.border, lineWidth: 1))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain).disabled(l.url.isEmpty).padding(.vertical, 3)
    }

    private var suggestCard: some View {
        SiteCard(title: "Suggest a tool") {
            Muted("Know a tool that should be here? Admins take a look at every idea.", size: 13)
            Field(label: "Name", text: $name).onChange(of: name) { if name.count > 60 { name = String(name.prefix(60)) } }
            Field(label: "Web address (optional, https://…)", text: $url, keyboard: .URL)
                .textInputAutocapitalization(.never).autocorrectionDisabled()
                .onChange(of: url) { if url.count > 300 { url = String(url.prefix(300)) } }
            Field(label: "What it does (optional)", text: $description)
                .onChange(of: description) { if description.count > 200 { description = String(description.prefix(200)) } }
            SmallButton("Send idea", enabled: !name.trimmingCharacters(in: .whitespaces).isEmpty && !actions.busy) {
                let body: JSON = ["name": name, "url": url, "description": description]
                actions.run("Thanks! An admin will take a look.", then: { name = ""; url = ""; description = "" }) {
                    try await Site.send("POST", "/api/tools/suggestions", body)
                }
            }.padding(.top, 4)
        }
    }
}
