import Foundation
import MhsCore

// What /api/groups and a group's endpoints send, as the Groups pages use it (the Android app's GroupsScreen.kt
// models: GroupCard, GroupDetail, Board, Poll).

let groupsKinds: [(key: String, label: String)] = [("club", "Club"), ("sport", "Sport"), ("group", "Student group")]
let groupsJoinPolicies: [(key: String, label: String)] = [("open", "Anyone can join"), ("approval", "Leaders approve each request")]
private let memberRoles: Set<String> = ["leader", "member", "advisor"]

struct GroupsCard: Identifiable {
    let id: String, name: String, kind: String, description: String, joinPolicy: String
    let approved: Bool
    let advisor: String
    let memberCount: Int
    let myRole: String?

    init(_ o: JSON) {
        id = o.string("id"); name = o.string("name"); kind = o.string("kind"); description = o.string("description")
        joinPolicy = o.string("joinPolicy"); approved = o.bool("approved"); advisor = o.string("advisor")
        memberCount = o.int("memberCount") ?? 0; myRole = o.str("myRole")
    }

    var member: Bool { myRole.map(memberRoles.contains) ?? false }
    var sub: String {
        "\(groupsKinds.first { $0.key == kind }?.label ?? kind) · \(memberCount) member\(memberCount == 1 ? "" : "s")"
    }
}

struct GroupsMember: Identifiable { let person: FriendsPerson; let role: String; var id: String { person.id } }
struct GroupsLink: Hashable { let title: String, url: String }

struct GroupsDetail {
    let card: GroupsCard
    let links: [GroupsLink]
    let canManage: Bool
    let members: [GroupsMember]?
    let requests: [FriendsPerson]?
    let advisorInvites: [FriendsPerson]?

    init(_ o: JSON) {
        card = GroupsCard(o)
        links = o.objs("links").map { GroupsLink(title: $0.string("title"), url: $0.string("url")) }
        canManage = o.bool("canManage")
        members = (o["members"] as? [JSON]).map { $0.map { GroupsMember(person: FriendsPerson($0), role: $0.string("role")) } }
        requests = (o["requests"] as? [JSON]).map { $0.map(FriendsPerson.init) }
        advisorInvites = (o["advisorInvites"] as? [JSON]).map { $0.map(FriendsPerson.init) }
    }
}

struct GroupsReply: Identifiable {
    let id: String, text: String, created: Date, by: FriendsPerson
    let canDelete: Bool, mine: Bool, hidden: Bool
}

struct GroupsPost: Identifiable {
    let id: String, text: String, announcement: Bool, created: Date, by: FriendsPerson
    let canDelete: Bool, mine: Bool, hidden: Bool
    let replies: [GroupsReply]
}

struct GroupsPoll: Identifiable {
    let id: String, question: String
    let options: [String], counts: [Int]
    let closed: Bool
    let myVote: Int?
    let canManage: Bool, mine: Bool, hidden: Bool
}

struct GroupsBoard {
    let posts: [GroupsPost]
    let polls: [GroupsPoll]

    init(_ o: JSON) {
        func by(_ o: JSON) -> FriendsPerson { FriendsPerson(o.obj("by") ?? ["name": "Former student"]) }
        func at(_ o: JSON) -> Date { o.date("created") ?? Date() }
        posts = o.objs("posts").map { p in
            GroupsPost(id: p.string("id"), text: p.string("text"), announcement: p.bool("announcement"), created: at(p), by: by(p),
                       canDelete: p.bool("canDelete"), mine: p.bool("mine"), hidden: p.bool("hidden"),
                       replies: p.objs("replies").map { r in
                           GroupsReply(id: r.string("id"), text: r.string("text"), created: at(r), by: by(r),
                                       canDelete: r.bool("canDelete"), mine: r.bool("mine"), hidden: r.bool("hidden"))
                       })
        }
        polls = o.objs("polls").map { p in
            GroupsPoll(id: p.string("id"), question: p.string("question"), options: p.strings("options"),
                       counts: (p["counts"] as? [Any])?.map { ($0 as? NSNumber)?.intValue ?? 0 } ?? [],
                       closed: p.bool("closed"), myVote: p.has("myVote") ? p.int("myVote") : nil,
                       canManage: p.bool("canManage"), mine: p.bool("mine"), hidden: p.bool("hidden"))
        }
    }
}

/// An event of a group (the Android app's data/Models.kt Event), for the group page's Events card.
struct GroupsEvent: Identifiable {
    struct Repeat { let days: [Int]; let until: String; let skipNoSchool: Bool }
    struct Signup { let count: Int, limit: Int; let me: Bool; let people: [String] }

    let id: String, title: String, date: String
    let endDate: String?, time: String?, endTime: String?, location: String?, category: String?, description: String?, visibility: String?
    let groupName: String?
    let by: String?
    let signedIn: Bool, own: Bool, mine: Bool, hidden: Bool
    let repeatInfo: Repeat?
    let next: String?
    let signup: Signup?
    let invitees: [String]

    init(_ o: JSON) {
        id = o.string("id"); title = o.string("title"); date = o.string("date")
        endDate = o.str("endDate"); time = o.str("time"); endTime = o.str("endTime"); location = o.str("location")
        category = o.str("category"); description = o.str("description"); visibility = o.str("visibility")
        groupName = o.obj("group")?.str("name")
        by = o.str("by"); signedIn = o["by"] != nil; own = o.bool("own"); mine = o.bool("mine"); hidden = o.bool("hidden")
        repeatInfo = o.obj("repeat").map { r in
            Repeat(days: (r["days"] as? [Any])?.compactMap { ($0 as? NSNumber)?.intValue } ?? [], until: r.string("until"),
                   skipNoSchool: r.has("skipNoSchool") ? r.bool("skipNoSchool") : true)
        }
        next = o.str("next")
        signup = o.obj("signup").map { s in
            Signup(count: s.int("count") ?? 0, limit: s.int("limit") ?? 0, me: s.bool("me"), people: s.objs("people").map { $0.string("name") })
        }
        invitees = o.objs("invitees").map { $0.string("name") }
    }

    /// Multi-day events end on endDate; repeating ones on their last week.
    var end: String { repeatInfo?.until ?? endDate ?? date }
}
