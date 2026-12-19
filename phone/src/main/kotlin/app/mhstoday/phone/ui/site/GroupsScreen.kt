package app.mhstoday.phone.ui.site

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.Event
import app.mhstoday.phone.data.Person
import app.mhstoday.phone.data.SiteData
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import app.mhstoday.phone.data.str
import app.mhstoday.phone.data.strings
import app.mhstoday.shared.SimpleMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

val GROUP_KINDS = linkedMapOf("club" to "Club", "sport" to "Sport", "group" to "Student group")
private val JOIN_POLICIES = listOf("open" to "Anyone can join", "approval" to "Leaders approve each request")
private val MEMBER_ROLES = setOf("leader", "member", "advisor")

data class GroupCard(
    val id: String, val name: String, val kind: String, val description: String, val joinPolicy: String, val approved: Boolean,
    val advisor: String, val memberCount: Int, val myRole: String?,
) {
    val member get() = myRole in MEMBER_ROLES
    val sub get() = "${GROUP_KINDS[kind] ?: kind} · $memberCount member${if (memberCount == 1) "" else "s"}"

    companion object {
        fun from(o: JSONObject) = GroupCard(
            o.optString("id"), o.optString("name"), o.optString("kind"), o.optString("description"), o.optString("joinPolicy"),
            o.optBoolean("approved"), o.optString("advisor"), o.optInt("memberCount"), o.str("myRole"),
        )
    }
}

data class Member(val person: Person, val role: String)
data class GroupLink(val title: String, val url: String)

data class GroupDetail(
    val card: GroupCard, val links: List<GroupLink>, val canManage: Boolean,
    val members: List<Member>?, val requests: List<Person>?, val advisorInvites: List<Person>?,
) {
    companion object {
        fun from(o: JSONObject) = GroupDetail(
            GroupCard.from(o),
            o.optJSONArray("links")?.objects()?.map { GroupLink(it.optString("title"), it.optString("url")) } ?: emptyList(),
            o.optBoolean("canManage"),
            o.optJSONArray("members")?.objects()?.map { Member(Person.from(it), it.optString("role")) },
            o.optJSONArray("requests")?.objects()?.map(Person::from),
            o.optJSONArray("advisorInvites")?.objects()?.map(Person::from),
        )
    }
}

data class BoardReply(val id: String, val text: String, val created: Long, val by: Person, val canDelete: Boolean, val mine: Boolean, val hidden: Boolean)
data class BoardPost(
    val id: String, val text: String, val announcement: Boolean, val created: Long, val by: Person,
    val canDelete: Boolean, val mine: Boolean, val hidden: Boolean, val replies: List<BoardReply>,
)
data class Poll(
    val id: String, val question: String, val options: List<String>, val counts: List<Int>, val closed: Boolean,
    val myVote: Int?, val canManage: Boolean, val mine: Boolean, val hidden: Boolean,
)
data class Board(val posts: List<BoardPost>, val polls: List<Poll>) {
    companion object {
        private fun by(o: JSONObject) = Person.from(o.optJSONObject("by") ?: JSONObject().put("name", "Former student"))
        fun from(o: JSONObject) = Board(
            o.optJSONArray("posts")?.objects()?.map { p ->
                BoardPost(
                    p.optString("id"), p.optString("text"), p.optBoolean("announcement"), p.optLong("created"), by(p),
                    p.optBoolean("canDelete"), p.optBoolean("mine"), p.optBoolean("hidden"),
                    p.optJSONArray("replies")?.objects()?.map { r ->
                        BoardReply(r.optString("id"), r.optString("text"), r.optLong("created"), by(r), r.optBoolean("canDelete"), r.optBoolean("mine"), r.optBoolean("hidden"))
                    } ?: emptyList(),
                )
            } ?: emptyList(),
            o.optJSONArray("polls")?.objects()?.map { p ->
                val counts = p.optJSONArray("counts") ?: JSONArray()
                Poll(
                    p.optString("id"), p.optString("question"), p.optJSONArray("options").strings(),
                    (0 until counts.length()).map { counts.optInt(it) }, p.optBoolean("closed"),
                    if (p.isNull("myVote") || !p.has("myVote")) null else p.optInt("myVote"),
                    p.optBoolean("canManage"), p.optBoolean("mine"), p.optBoolean("hidden"),
                )
            } ?: emptyList(),
        )
    }
}

// ---- the directory (groups.js) -------------------------------------------------------------------------

private data class GroupsData(val me: User, val groups: List<GroupCard>)

@Composable
fun GroupsScreen(snap: Snapshot, go: (String) -> Unit) {
    val loader = rememberLoader(snap.signedIn) {
        coroutineScope {
            val me = async { User.from(obj("/api/me").optJSONObject("user")) ?: throw SiteData.NotSignedIn() }
            val groups = async { arr("/api/groups").objects().map(GroupCard::from) }
            val u = me.await()
            // invitations (and, for admins, groups waiting for approval) first, then mine, then the rest
            val rank = { g: GroupCard -> if (g.myRole == "invited" || (u.admin && !g.approved)) 0 else if (g.member) 1 else 2 }
            GroupsData(u, groups.await().sortedWith(compareBy<GroupCard>(rank).thenBy { it.name.lowercase() }))
        }
    }
    val actions = rememberActions()
    val reload = { loader.reload() }
    var q by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("") }
    var mine by rememberSaveable { mutableStateOf(false) }
    val d = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        item { PageTitle("Groups", "Clubs, sports and student groups") }
        item {
            SiteCard {
                TextInput("Search groups", q, { q = it }, max = 60)
                FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = kind.isEmpty(), onClick = { kind = "" }, label = { Text("All") })
                    for ((k, label) in GROUP_KINDS) FilterChip(selected = kind == k, onClick = { kind = if (kind == k) "" else k }, label = { Text(label) })
                    FilterChip(selected = mine, onClick = { mine = !mine }, label = { Text("Mine") })
                }
            }
        }
        val needle = q.trim().lowercase()
        val shown = d.groups.filter { g ->
            (kind.isEmpty() || g.kind == kind) && (!mine || g.member) && (needle.isEmpty() || "${g.name} ${g.description}".lowercase().contains(needle))
        }
        if (shown.isEmpty()) item {
            SiteCard {
                Muted(when {
                    d.groups.isNotEmpty() -> "No groups match."
                    d.me.teacher -> "No groups yet. When a club's student leaders invite you to be its advisor, the invitation shows up here."
                    else -> "No groups yet. Start one below!"
                })
            }
        }
        for (g in shown) item(key = g.id) {
            SiteCard(Modifier.clickable { go("group:${g.id}") }) {
                Strong(g.name, size = 18.sp, color = site.link)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Muted(g.sub, size = 13.sp)
                    if (!g.approved) { HGap(); Badge("Waiting for approval", site.border, site.text) }
                }
                if (g.myRole == "invited") Small("Its leaders asked you to be the advisor.")
                if (g.description.isNotEmpty()) Small(if (g.description.length > 160) g.description.take(157) + "…" else g.description)
                ButtonRow {
                    JoinControls(g, d.me, actions, reload)
                    if (d.me.admin && !g.approved) SecondaryButton("Approve", !actions.busy) {
                        actions.run("${g.name} approved", then = reload) { send("PUT", "/api/admin/groups/${g.id}", JSONObject().put("approved", true)) }
                    }
                    LinkButton("Open →") { go("group:${g.id}") }
                }
            }
        }
        if (!d.me.teacher) item { CreateGroupCard(actions) { go("group:$it") } }
    }
}

/** Leader / Member badge, or Join / Ask to join, or the advisor invitation's buttons. */
@Composable
private fun JoinControls(g: GroupCard, me: User, actions: Actions, reload: () -> Unit, onDecline: () -> Unit = reload) {
    when (g.myRole) {
        "leader" -> Badge("Leader")
        "advisor" -> Badge("Advisor")
        "member" -> Badge("Member")
        "requested" -> Muted("Request sent. Waiting for a leader", size = 13.sp)
        "invited" -> {
            SmallButton("Be the advisor", !actions.busy) {
                actions.run("You're the advisor of ${g.name}", then = reload) { send("POST", "/api/groups/${g.id}/advisor-invites/accept", JSONObject()) }
            }
            SecondaryButton("Decline", !actions.busy) {
                actions.run("Invitation declined", then = onDecline) { send("DELETE", "/api/groups/${g.id}/advisor-invites/${me.id}") }
            }
        }
        else -> if (g.approved && !me.teacher) SmallButton(if (g.joinPolicy == "open") "Join" else "Ask to join", !actions.busy) {
            actions.run(then = reload) {
                val r = send("POST", "/api/groups/${g.id}/join", JSONObject()) as? JSONObject
                val joined = r?.optString("myRole") == "member"
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    actions.toast(if (joined) "You joined ${g.name}" else "Request sent to ${g.name}'s leaders")
                }
            }
        }
    }
}

@Composable
private fun CreateGroupCard(actions: Actions, opened: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("club") }
    var description by rememberSaveable { mutableStateOf("") }
    var join by rememberSaveable { mutableStateOf("open") }
    SiteCard(title = "Start a group", aside = { if (!open) LinkButton("Start one") { open = true } }) {
        if (!open) { Muted("An admin approves new groups before they're listed for everyone.", size = 13.sp); return@SiteCard }
        TextInput("Name", name, { name = it }, max = 60)
        SelectField("Kind", kind, GROUP_KINDS.toList(), { kind = it })
        TextInput("What it's about", description, { description = it }, max = 600, lines = 3)
        SelectField("Who can join", join, JOIN_POLICIES, { join = it })
        Muted("You'll be its leader. An admin approves it before it's listed for everyone.", size = 13.sp)
        ButtonRow {
            SmallButton("Start the group", name.isNotBlank() && !actions.busy) {
                var id: String? = null
                actions.run("Group created", then = { id?.let(opened) }) {
                    val r = send("POST", "/api/groups", JSONObject().put("name", name).put("kind", kind).put("description", description).put("joinPolicy", join))
                    id = (r as? JSONObject)?.str("id")
                }
            }
            SecondaryButton("Cancel") { open = false }
        }
    }
}

// ---- one group (group.js) ------------------------------------------------------------------------------

private data class GroupData(val me: User, val g: GroupDetail?, val missing: String?, val board: Board?, val boardError: String?, val events: List<Event>?)

@Composable
fun GroupScreen(snap: Snapshot, id: String, go: (String) -> Unit, back: () -> Unit) {
    val cal = snap.calendar
    val today = cal?.let { SimpleMode.schoolNow(it.tz, snap.offsetMs).date.toString() } ?: todayIso()
    val loader = rememberLoader(snap.signedIn, id) {
        val me = User.from(obj("/api/me").optJSONObject("user")) ?: throw SiteData.NotSignedIn()
        val g = try {
            GroupDetail.from(obj("/api/groups/${enc(id)}"))
        } catch (e: SiteData.NotSignedIn) { throw e } catch (e: Exception) {
            val notFound = (e as? app.mhstoday.shared.Api.HttpError)?.status == 404
            return@rememberLoader GroupData(me, null, if (notFound) "That group doesn't exist, or it hasn't been approved yet." else e.message, null, null, null)
        }
        coroutineScope {
            val events = async { maybe { arr("/api/events?group=${enc(g.card.id)}").objects().map(Event::from) } }
            val board = async {
                if (!g.card.member && !me.admin) null to null
                else try { Board.from(obj("/api/groups/${enc(g.card.id)}/board")) to null } catch (e: SiteData.NotSignedIn) { throw e } catch (e: Exception) { null to (e.message ?: "") }
            }
            val (b, be) = board.await()
            GroupData(me, g, null, b, be, events.await())
        }
    }
    val actions = rememberActions()
    val reload = { loader.reload() }
    val d = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        val g = d.g
        if (g == null) {
            item { PageTitle("Group") }
            item { Notice(d.missing ?: "That group didn't load.", error = true) }
            return@Page
        }
        val c = g.card
        item { GroupHead(d.me, g, actions, reload, back) }
        if (!g.requests.isNullOrEmpty()) item {
            SiteCard(title = "Requests to join") {
                for (p in g.requests) MemberRow(p, null) {
                    SmallButton("Accept", !actions.busy) { setRole(actions, c, p, "member", "${p.name} joined", reload) }
                    HGap(4.dp)
                    SecondaryButton("Decline", !actions.busy) { setRole(actions, c, p, null, "Request declined", reload) }
                }
            }
        }
        if (d.board != null || d.boardError != null) {
            item { BoardCard(c, g.canManage, d.board, d.boardError, actions, reload) }
            if (d.board != null && (d.board.polls.isNotEmpty() || g.canManage)) item { PollsCard(c, g.canManage, d.board.polls, actions, reload) }
        }
        item {
            SiteCard(title = "Events", aside = { if (g.canManage) LinkButton("Add an event") { go("events") } }) {
                val upcoming = d.events?.filter { it.end >= today }
                when {
                    upcoming == null -> Muted("The events didn't load.")
                    upcoming.isEmpty() -> Muted("No upcoming events.")
                    else -> upcoming.forEachIndexed { i, e -> if (i > 0) Divider(); EventRow(e, today, actions, reload, go) }
                }
                if (g.canManage) Muted("On the Events page, pick this group under \"Post as\" to add one for it.", size = 13.sp)
            }
        }
        if (g.members != null) item { MembersCard(d.me, g, actions, reload) }
        if (g.canManage) {
            item { AdvisorCard(c, g.advisorInvites ?: emptyList(), actions, reload) }
            item { EditGroupCard(g, actions, reload, back) }
        }
    }
}

@Composable
private fun GroupHead(me: User, g: GroupDetail, actions: Actions, reload: () -> Unit, back: () -> Unit) {
    val c = g.card
    val context = LocalContext.current
    var leave by remember { mutableStateOf(false) }
    SiteCard {
        Text(c.name, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = site.text)
        FlowRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
            Muted(c.sub, size = 14.sp)
            if (c.myRole == "leader") Badge("You lead this group")
            if (c.myRole == "advisor") Badge("You're the advisor")
            if (!c.approved) Badge("Waiting for an admin to approve it", site.border, site.text)
        }
        if (c.description.isNotEmpty()) Small(c.description)
        if (c.advisor.isNotEmpty()) Small("Advisor: ${c.advisor}")
        for (l in g.links) LinkButton(l.title) {
            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.url))) } catch (_: Exception) { actions.toast("No app can open that link") }
        }
        ButtonRow {
            if (c.member) SecondaryButton("Leave group", !actions.busy) { leave = true }
            else JoinControls(c, me, actions, reload, onDecline = back)
            if (me.admin && !c.approved) SmallButton("Approve group", !actions.busy) {
                actions.run("Group approved", then = reload) { send("PUT", "/api/admin/groups/${c.id}", JSONObject().put("approved", true)) }
            }
            if (me.admin && c.approved) LinkButton("Unlist") {
                actions.run("Group unlisted", then = reload) { send("PUT", "/api/admin/groups/${c.id}", JSONObject().put("approved", false)) }
            }
        }
    }
    if (leave) ConfirmDialog("Leave ${c.name}?", yes = "Leave", onDismiss = { leave = false }) {
        actions.run("You left ${c.name}", then = reload) { send("POST", "/api/groups/${c.id}/leave", JSONObject()) }
    }
}

private fun setRole(actions: Actions, g: GroupCard, p: Person, role: String?, message: String, reload: () -> Unit) =
    actions.run(message, then = reload) { send("PUT", "/api/groups/${g.id}/members/${p.id}", JSONObject().put("role", role ?: JSONObject.NULL)) }

@Composable
private fun MemberRow(p: Person, role: String?, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        AvatarView(p.name, p.avatar, 32.dp); HGap(10.dp)
        Column(Modifier.weight(1f)) {
            Strong(p.name, size = 15.sp)
            if (role != null && role != "member") Muted(role, size = 13.sp)
        }
        actions()
    }
}

@Composable
private fun MembersCard(me: User, g: GroupDetail, actions: Actions, reload: () -> Unit) {
    val c = g.card
    var remove by remember { mutableStateOf<Person?>(null) }
    SiteCard(title = "Members") {
        for (m in g.members.orEmpty()) {
            val p = m.person
            MemberRow(p, m.role)
            if (g.canManage && p.id != me.id) Row(Modifier.padding(start = 42.dp)) {
                if (m.role != "advisor") LinkButton(if (m.role == "leader") "Remove leader" else "Make leader", enabled = !actions.busy) {
                    if (m.role == "leader") setRole(actions, c, p, "member", "${p.name} is no longer a leader", reload)
                    else setRole(actions, c, p, "leader", "${p.name} is now a leader", reload)
                }
                if (me.admin) LinkButton(if (m.role == "advisor") "Remove advisor" else "Make advisor", enabled = !actions.busy) {
                    if (m.role == "advisor") setRole(actions, c, p, "member", "${p.name} is no longer the advisor", reload)
                    else setRole(actions, c, p, "advisor", "${p.name} is now an advisor", reload)
                }
                // (an advisor is changed or removed by an admin only)
                if (m.role != "advisor" || me.admin) LinkButton("Remove", danger = true, enabled = !actions.busy) { remove = p }
            }
        }
    }
    remove?.let { p ->
        ConfirmDialog("Remove ${p.name} from the group?", yes = "Remove", onDismiss = { remove = null }) {
            setRole(actions, c, p, null, "${p.name} removed", reload)
        }
    }
}

// ---- the board ---------------------------------------------------------------------------------------

private fun ago(ms: Long): String {
    val m = (System.currentTimeMillis() - ms) / 60000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 1440 -> "${m / 60} h ago"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
    }
}

@Composable
private fun BoardCard(g: GroupCard, canManage: Boolean, board: Board?, error: String?, actions: Actions, reload: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var announce by rememberSaveable { mutableStateOf(false) }
    SiteCard(title = "Board") {
        TextInput("Write a post", text, { text = it }, max = 1000, lines = 3)
        if (canManage) CheckRow("Announcement (members get a notification)", announce) { announce = it }
        SmallButton("Post", text.isNotBlank() && !actions.busy) {
            actions.run("Posted", then = { text = ""; announce = false; reload() }) {
                send("POST", "/api/groups/${g.id}/posts", JSONObject().put("text", text).put("announcement", announce))
            }
        }
        Gap(6.dp)
        if (error != null) Notice("The board didn't load: $error", error = true)
        val posts = board?.posts.orEmpty()
        if (board != null && posts.isEmpty()) Muted("No posts yet. Say hi!")
        for (p in posts) { Divider(); PostView(g, p, actions, reload) }
    }
}

@Composable
private fun PostView(g: GroupCard, p: BoardPost, actions: Actions, reload: () -> Unit) {
    val c = site
    var reply by rememberSaveable(p.id) { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .then(if (p.announcement) Modifier.background(c.current, RoundedCornerShape(8.dp)).padding(8.dp) else Modifier),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarView(p.by.name, p.by.avatar, 30.dp); HGap(8.dp)
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Strong(p.by.name, size = 15.sp)
                    if (p.announcement) { HGap(); Badge("Announcement") }
                    if (p.hidden) { HGap(); Badge("Hidden after reports", c.border, c.text) }
                }
                Muted(ago(p.created), size = 12.sp)
            }
        }
        Gap()
        Text(p.text, fontSize = 15.sp, color = c.text)
        for (r in p.replies) Row(Modifier.padding(start = 12.dp, top = 6.dp)) {
            Box(Modifier.padding(end = 8.dp).height(36.dp).padding(vertical = 2.dp).background(c.border).fillMaxHeight().padding(start = 2.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.by.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Muted(" · ${ago(r.created)}", size = 12.sp)
                    if (r.hidden) { HGap(); Badge("Hidden", c.border, c.text) }
                    if (r.canDelete) DeleteLink(null, actions, reload) { send("DELETE", "/api/groups/${g.id}/posts/${p.id}/replies/${r.id}") }
                    if (!r.mine) ReportLink("reply", r.id, "${r.by.name}'s reply", actions, JSONObject().put("group", g.id).put("post", p.id).put("id", r.id))
                }
                Text(r.text, fontSize = 14.sp, color = c.text)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            TextInput("Reply…", reply, { reply = it }, max = 1000, modifier = Modifier.weight(1f))
            HGap()
            SecondaryButton("Reply", reply.isNotBlank() && !actions.busy) {
                actions.run(then = { reply = ""; reload() }) { send("POST", "/api/groups/${g.id}/posts/${p.id}/replies", JSONObject().put("text", reply)) }
            }
        }
        Row {
            if (p.canDelete) DeleteLink("Delete this post and its replies?", actions, reload) { send("DELETE", "/api/groups/${g.id}/posts/${p.id}") }
            if (!p.mine) ReportLink("post", p.id, "${p.by.name}'s post", actions, JSONObject().put("group", g.id).put("id", p.id))
        }
    }
}

@Composable
private fun PollsCard(g: GroupCard, canManage: Boolean, polls: List<Poll>, actions: Actions, reload: () -> Unit) {
    val c = site
    SiteCard(title = "Polls") {
        if (polls.isEmpty()) Muted("No polls yet.")
        polls.forEachIndexed { i, p ->
            if (i > 0) Divider()
            val total = p.counts.sum()
            Column(Modifier.padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Strong(p.question, size = 15.sp, modifier = Modifier.weight(1f, fill = false))
                    if (p.closed) Muted(" · closed", size = 13.sp)
                    if (p.hidden) { HGap(); Badge("Hidden", c.border, c.text) }
                }
                p.options.forEachIndexed { j, o ->
                    val count = p.counts.getOrElse(j) { 0 }
                    val share = if (total > 0) count.toFloat() / total else 0f
                    val picked = p.myVote == j
                    Box(
                        Modifier.padding(top = 6.dp).fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp))
                            .border(if (picked) 2.dp else 1.dp, if (picked) c.primary else c.border, RoundedCornerShape(8.dp))
                            .clickable(enabled = !p.closed && !actions.busy) {
                                actions.run(then = reload) { send("POST", "/api/groups/${g.id}/polls/${p.id}/vote", JSONObject().put("choice", j)) }
                            },
                    ) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(share).background(if (c.dark) c.primary.copy(alpha = 0.25f) else c.primary.copy(alpha = 0.12f)))
                        Row(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(o, fontSize = 15.sp, color = c.text, modifier = Modifier.weight(1f), fontWeight = if (picked) FontWeight.Bold else null)
                            Text("$count", fontSize = 14.sp, color = c.muted)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Muted("$total vote${if (total == 1) "" else "s"}" + if (p.myVote != null && !p.closed) " · tap another choice to change your vote" else "", size = 13.sp,
                        modifier = Modifier.weight(1f, fill = false))
                }
                Row {
                    if (p.canManage) {
                        LinkButton(if (p.closed) "Reopen" else "Close", enabled = !actions.busy) {
                            actions.run(then = reload) { send("PUT", "/api/groups/${g.id}/polls/${p.id}", JSONObject().put("closed", !p.closed)) }
                        }
                        DeleteLink("Delete this poll?", actions, reload) { send("DELETE", "/api/groups/${g.id}/polls/${p.id}") }
                    }
                    if (!p.mine) ReportLink("poll", p.id, "the poll \"${p.question}\"", actions, JSONObject().put("group", g.id).put("id", p.id))
                }
            }
        }
        if (canManage) NewPoll(g, actions, reload)
    }
}

@Composable
private fun NewPoll(g: GroupCard, actions: Actions, reload: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var question by rememberSaveable { mutableStateOf("") }
    var options by rememberSaveable { mutableStateOf("") }
    if (!open) { LinkButton("Start a poll") { open = true }; return }
    Divider()
    TextInput("Question", question, { question = it }, max = 200)
    TextInput("Choices (one per line)", options, { options = it }, max = 1000, lines = 4)
    ButtonRow {
        val list = options.lines().map { it.trim() }.filter { it.isNotEmpty() }
        SmallButton("Start the poll", question.isNotBlank() && list.size >= 2 && !actions.busy) {
            actions.run("Poll started", then = { question = ""; options = ""; open = false; reload() }) {
                send("POST", "/api/groups/${g.id}/polls", JSONObject().put("question", question).put("options", JSONArray(list)))
            }
        }
        SecondaryButton("Cancel") { open = false }
    }
}

// ---- leaders: the advisor, editing the group -----------------------------------------------------------

@Composable
private fun AdvisorCard(g: GroupCard, invites: List<Person>, actions: Actions, reload: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Person>?>(null) }
    SiteCard(title = "Staff advisor") {
        Muted("Invite a teacher who uses MHS Today to be the advisor. They can do everything a leader can.", size = 13.sp)
        if (invites.isNotEmpty()) {
            Strong("Waiting for an answer", size = 15.sp)
            for (p in invites) MemberRow(p, null) {
                LinkButton("Take back", danger = true, enabled = !actions.busy) {
                    actions.run("Invitation taken back", then = reload) { send("DELETE", "/api/groups/${g.id}/advisor-invites/${p.id}") }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextInput("Teacher's name", q, { q = it }, max = 60, modifier = Modifier.weight(1f))
            HGap()
            SecondaryButton("Find", q.isNotBlank() && !actions.busy) {
                actions.run {
                    val r = send("GET", "/api/groups/${g.id}/teachers?q=${enc(q.trim())}")
                    found = (r as? JSONArray)?.objects()?.map(Person::from) ?: emptyList()
                }
            }
        }
        found?.let { list ->
            if (list.isEmpty()) Muted("No teacher by that name uses MHS Today yet (or they are already in the group).", size = 13.sp)
            for (p in list) MemberRow(p, null) {
                SmallButton("Invite", !actions.busy) {
                    actions.run("Invitation sent to ${p.name}", then = { found = null; q = ""; reload() }) {
                        send("POST", "/api/groups/${g.id}/advisor-invites", JSONObject().put("id", p.id))
                    }
                }
            }
        }
    }
}

@Composable
private fun EditGroupCard(g: GroupDetail, actions: Actions, reload: () -> Unit, back: () -> Unit) {
    val c = g.card
    var open by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable(c.id, c.name) { mutableStateOf(c.name) }
    var kind by rememberSaveable(c.id, c.kind) { mutableStateOf(c.kind) }
    var description by rememberSaveable(c.id, c.description) { mutableStateOf(c.description) }
    var advisor by rememberSaveable(c.id, c.advisor) { mutableStateOf(c.advisor) }
    var join by rememberSaveable(c.id, c.joinPolicy) { mutableStateOf(c.joinPolicy) }
    val linkText = g.links.joinToString("\n") { "${it.title} | ${it.url}" }
    var links by rememberSaveable(c.id, linkText) { mutableStateOf(linkText) }
    var delete by remember { mutableStateOf(false) }
    SiteCard(title = "Edit group", aside = { LinkButton(if (open) "Hide" else "Edit") { open = !open } }) {
        if (!open) return@SiteCard
        TextInput("Name", name, { name = it }, max = 60)
        SelectField("Kind", kind, GROUP_KINDS.toList(), { kind = it })
        TextInput("What it's about", description, { description = it }, max = 600, lines = 3)
        TextInput("Staff advisor's name (optional)", advisor, { advisor = it }, max = 60)
        SelectField("Who can join", join, JOIN_POLICIES, { join = it })
        TextInput("Links: one per line, as Title | https://…", links, { links = it }, max = 2000, lines = 3)
        ButtonRow {
            SmallButton("Save changes", name.isNotBlank() && !actions.busy) {
                val list = JSONArray()
                for (line in links.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
                    val i = line.lastIndexOf('|')
                    list.put(if (i < 0) JSONObject().put("title", line).put("url", "") else JSONObject().put("title", line.take(i).trim()).put("url", line.drop(i + 1).trim()))
                }
                actions.run("Group saved", then = reload) {
                    send("PUT", "/api/groups/${c.id}", JSONObject().put("name", name).put("kind", kind).put("description", description)
                        .put("advisor", advisor).put("joinPolicy", join).put("links", list))
                }
            }
            LinkButton("Delete group", danger = true, enabled = !actions.busy) { delete = true }
        }
    }
    if (delete) ConfirmDialog("Delete ${c.name}? Its events are deleted too. This can't be undone.", onDismiss = { delete = false }) {
        actions.run("Group deleted", then = back) { send("DELETE", "/api/groups/${c.id}") }
    }
}
