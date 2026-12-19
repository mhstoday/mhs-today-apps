package app.mhstoday.phone.ui.site

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.Avatar
import app.mhstoday.phone.data.Demo
import app.mhstoday.phone.data.SiteData
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import app.mhstoday.phone.data.str
import app.mhstoday.phone.data.strings
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

// The Admin page (admin.js), for admins: Overview, Review, People, Announcements, Blocked words, Links & tools and
// Feedback. The calendar set-up (days off, special schedules, day letters), the audit log and backups stay on
// mhstoday.com: they need a big screen and are rarely changed.

private val ADMIN_TABS = listOf(
    "overview" to "Overview", "review" to "Review", "people" to "People", "notices" to "Announcements",
    "words" to "Blocked words", "links" to "Links & tools", "feedback" to "Feedback",
)

private fun plural(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"
private fun whenText(ms: Long) = SimpleDateFormat("MMM d, yyyy, h:mm a", Locale.US).format(Date(ms))
private fun agoText(ms: Long): String {
    if (ms <= 0) return "never"
    val d = ((System.currentTimeMillis() - ms) / 86_400_000).toInt()
    return when { d <= 0 -> "today"; d == 1 -> "yesterday"; d < 60 -> "$d days ago"; else -> SimpleDateFormat("M/d/yyyy", Locale.US).format(Date(ms)) }
}
private fun shortDay(iso: String) = Fmt.shortDay(iso)
private fun JSONArray?.list(): List<JSONObject> = this?.objects() ?: emptyList()

/** Someone on the site, as an admin sees them (/api/admin/users). */
private data class AdminUser(val o: JSONObject) {
    val id: String = o.optString("id")
    val name: String = o.optString("name")
    val email: String = o.optString("email")
    val fullName: String = o.optString("fullName")
    val role: String = o.optString("role", "student")
    val admin = o.optBoolean("admin")
    val owner = o.optBoolean("owner")
    val verified = o.optBoolean("verified")
    val locked = o.optBoolean("profileLocked")
    val teacherPending = o.optBoolean("teacherPending")
    val archived = o.optJSONObject("archived")
    val grade: Int? = if (o.isNull("grade")) null else o.optInt("grade").takeIf { it > 0 }
    val lastSeen = o.optLong("lastSeen")
    val avatar = o.optJSONObject("avatar").let { Avatar(it?.optString("emoji") ?: "", it?.optString("color")?.ifEmpty { null } ?: "blue") }
    val hasPhoto = o.str("photo") != null || o.str("pendingPhoto") != null
}

private class AdminData(
    val me: User,
    val status: JSONObject = JSONObject(),
    val users: List<AdminUser> = emptyList(),
    val pendingGroups: List<GroupCard> = emptyList(),
    val ideas: List<JSONObject> = emptyList(),
    val visits: List<JSONObject> = emptyList(),
    val reportsOpen: List<JSONObject> = emptyList(),
    val reportsDone: List<JSONObject> = emptyList(),
    val photos: List<JSONObject> = emptyList(),
    val notices: JSONObject = JSONObject(),
    val links: List<JSONObject> = emptyList(),
    val tools: List<JSONObject> = emptyList(),
    val feedback: List<JSONObject> = emptyList(),
)

@Composable
fun AdminScreen(snap: Snapshot, go: (String) -> Unit) {
    var tab by rememberSaveable { mutableStateOf("overview") }
    val loader = rememberLoader(snap.signedIn, tab) {
        val me = User.from(obj("/api/me").optJSONObject("user")) ?: throw SiteData.NotSignedIn()
        if (!me.admin) return@rememberLoader AdminData(me)
        coroutineScope {
            when (tab) {
                "overview" -> {
                    val status = async { obj("/api/admin/status") }
                    val users = async { arr("/api/admin/users").list().map(::AdminUser) }
                    val groups = async { maybe { arr("/api/groups").list().map(GroupCard::from).filter { !it.approved } } ?: emptyList() }
                    val ideas = async { maybe { arr("/api/admin/tool-suggestions").list() } ?: emptyList() }
                    val visits = async { maybe { obj("/api/admin/visits").optJSONArray("days").list() } ?: emptyList() }
                    AdminData(me, status.await(), users.await(), groups.await(), ideas.await(), visits.await())
                }
                "review" -> {
                    val r = async { obj("/api/admin/reports") }
                    val photos = async { maybe { arr("/api/admin/photos").list() } ?: emptyList() }
                    val rr = r.await()
                    AdminData(me, reportsOpen = rr.optJSONArray("open").list(), reportsDone = rr.optJSONArray("done").list(), photos = photos.await())
                }
                "people" -> AdminData(me, users = arr("/api/admin/users").list().map(::AdminUser))
                "notices", "words" -> AdminData(me, notices = obj("/api/admin/notices"))
                "links" -> {
                    val l = async { arr("/api/links").list() }
                    val t = async { arr("/api/tools").list() }
                    AdminData(me, links = l.await(), tools = t.await())
                }
                else -> AdminData(me, feedback = arr("/api/admin/feedback").list())
            }
        }
    }
    val actions = rememberActions()
    val reload = { loader.reload() }
    val d = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        item { PageTitle("Admin") }
        if (!d.me.admin) { item { Notice("This page is for admins only.", error = true) }; return@Page }
        item {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((k, label) in ADMIN_TABS) FilterChip(selected = tab == k, onClick = { tab = k }, label = { Text(label) })
            }
        }
        when (tab) {
            "overview" -> {
                item { StatsCard(d) { tab = it } }
                item { QueueCard(d, actions, reload, go) { tab = it } }
                if (d.visits.isNotEmpty()) item { VisitsCard(d.visits) }
                item { SetupCard(d.status) }
            }
            "review" -> {
                if (d.photos.isNotEmpty()) item { PhotosCard(d.photos, actions, reload) }
                item {
                    SiteCard(title = "Reported") {
                        Muted("Something is hidden from everyone after three reports, until you keep or remove it.", size = 13.sp)
                        if (d.reportsOpen.isEmpty()) Muted("Nothing reported. 🎉")
                        d.reportsOpen.forEachIndexed { i, r -> if (i > 0) Divider(); ReportItem(r, true, actions, reload) }
                    }
                }
                if (d.reportsDone.isNotEmpty()) item {
                    var open by rememberSaveable { mutableStateOf(false) }
                    SiteCard(title = "Handled", aside = { LinkButton(if (open) "Hide" else "Show (${d.reportsDone.size})") { open = !open } }) {
                        if (open) d.reportsDone.forEachIndexed { i, r -> if (i > 0) Divider(); ReportItem(r, false, actions, reload) }
                    }
                }
            }
            "people" -> item { PeopleCard(d, actions, reload) }
            "notices" -> {
                item {
                    ListEditor(
                        "Announcements", "announcement", d.notices.optJSONArray("announcements").list(),
                        listOf(Field("text", "What it says", "long", 200), Field("start", "From", "date"), Field("end", "Until", "date"), Field("urgent", "Urgent (red, like a snow day)", "check")),
                        blank = { JSONObject().put("text", "").put("start", todayIso()).put("end", todayIso()).put("urgent", false) },
                        actions = actions, reload = reload,
                        row = { a ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Strong(a.optString("text"), size = 15.sp, modifier = Modifier.weight(1f, fill = false))
                                if (a.optBoolean("urgent")) { HGap(); KindBadge("test", "urgent") }
                            }
                            val s = a.optString("start"); val e = a.optString("end")
                            Muted((if (s == e) shortDay(s) else "${shortDay(s)} – ${shortDay(e)}") + if (e < todayIso()) " · over" else "", size = 13.sp)
                        },
                    ) { next -> send("PUT", "/api/admin/notices", JSONObject().put("announcements", JSONArray(next))) }
                }
                item {
                    ListEditor(
                        "Countdowns", "countdown", d.notices.optJSONArray("countdowns").list(),
                        listOf(Field("title", "Counts down to", "text", 60), Field("date", "Date", "date")),
                        blank = { JSONObject().put("title", "").put("date", LocalDate.now().plusDays(30).toString()) },
                        actions = actions, reload = reload,
                        row = { c ->
                            Strong(c.optString("title"), size = 15.sp)
                            Muted(shortDay(c.optString("date")) + if (c.optString("date") < todayIso()) " · over" else "", size = 13.sp)
                        },
                    ) { next -> send("PUT", "/api/admin/notices", JSONObject().put("countdowns", JSONArray(next))) }
                }
            }
            "words" -> item { WordsCard(d.notices.optJSONArray("blockedWords").strings(), actions, reload) }
            "links" -> {
                item {
                    ListEditor(
                        "Tools", "tool", d.tools,
                        listOf(Field("name", "Name", "text", 60), Field("url", "Web address (empty = coming soon)", "text", 500), Field("description", "What it does", "long", 200)),
                        blank = { JSONObject().put("name", "").put("url", "").put("description", "") },
                        actions = actions, reload = reload,
                        row = { t ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Strong(t.optString("name"), size = 15.sp)
                                if (t.optString("url").isEmpty()) { HGap(); Badge("Coming soon", site.border, site.text) }
                            }
                            val sub = listOf(host(t.optString("url")), t.optString("description")).filter { it.isNotEmpty() }.joinToString(" · ")
                            if (sub.isNotEmpty()) Muted(sub, size = 13.sp)
                        },
                    ) { next -> send("PUT", "/api/admin/tools", JSONObject().put("tools", JSONArray(next))) }
                }
                item {
                    ListEditor(
                        "Links", "link", d.links,
                        listOf(Field("title", "Title", "text", 80), Field("url", "Web address", "text", 500), Field("category", "Category", "text", 40), Field("description", "Short description (optional)", "long", 160)),
                        blank = { JSONObject().put("title", "").put("url", "https://").put("category", d.links.lastOrNull()?.optString("category") ?: "").put("description", "") },
                        groupBy = { it.optString("category") },
                        actions = actions, reload = reload,
                        row = { l ->
                            Strong(l.optString("title"), size = 15.sp)
                            Muted(listOf(host(l.optString("url")), l.optString("description")).filter { it.isNotEmpty() }.joinToString(" · "), size = 13.sp)
                        },
                    ) { next -> send("PUT", "/api/admin/links", JSONObject().put("links", JSONArray(next))) }
                }
            }
            else -> item { FeedbackInbox(d.feedback, actions, reload) }
        }
        item {
            SiteCard {
                Muted("The calendar set-up (day letters, days off, special schedules), the audit log and backups are on mhstoday.com (Admin).", size = 13.sp)
            }
        }
    }
}

private fun host(url: String) = runCatching { android.net.Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: if (url.isEmpty()) "" else url

// ---- Overview ------------------------------------------------------------------------------------------

@Composable
private fun StatsCard(d: AdminData, open: (String) -> Unit) {
    val s = d.status
    SiteCard {
        Row(Modifier.fillMaxWidth()) {
            Stat(s.optInt("users"), if (s.optInt("users") == 1) "person" else "people", Modifier.weight(1f)) { open("people") }
            Stat(s.optInt("events"), if (s.optInt("events") == 1) "event" else "events", Modifier.weight(1f)) {}
            Stat(s.optInt("groups"), if (s.optInt("groups") == 1) "group" else "groups", Modifier.weight(1f)) {}
            Stat(s.optInt("feedbackNew"), "new feedback", Modifier.weight(1f)) { open("feedback") }
        }
    }
}

@Composable
private fun Stat(n: Int, label: String, modifier: Modifier, onClick: () -> Unit) =
    Column(modifier.clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = site.text)
        Muted(label, size = 12.sp, center = true)
    }

@Composable
private fun QueueRow(badge: String, title: String, sub: String?, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Badge(badge, site.border, site.text); HGap(); Strong(title, size = 15.sp) }
        if (!sub.isNullOrEmpty()) Muted(sub, size = 13.sp)
        ButtonRow { actions() }
    }
}

@Composable
private fun QueueCard(d: AdminData, actions: Actions, reload: () -> Unit, go: (String) -> Unit, open: (String) -> Unit) {
    val s = d.status
    val teachers = d.users.filter { it.teacherPending && it.archived == null }
    var deleteGroup by remember { mutableStateOf<GroupCard?>(null) }
    SiteCard(title = "Waiting for you") {
        var any = false
        for (u in teachers) {
            any = true
            QueueRow("New teacher", u.fullName.ifEmpty { u.name }, "${u.email} · approve only if this is really a Mukwonago teacher") {
                SmallButton("Approve", !actions.busy) { actions.run("${u.name} approved as a teacher", then = reload) { send("PUT", "/api/admin/users/${u.id}", JSONObject().put("teacherApproved", true)) } }
                LinkButton("Make student", enabled = !actions.busy) { actions.run("${u.name} is now a student account", then = reload) { send("PUT", "/api/admin/users/${u.id}", JSONObject().put("role", "student")) } }
            }
        }
        for (g in d.pendingGroups) {
            any = true
            QueueRow("New group", g.name, listOf(GROUP_KINDS[g.kind] ?: g.kind, g.description.take(120)).filter { it.isNotEmpty() }.joinToString(" · ")) {
                SmallButton("Approve", !actions.busy) { actions.run("${g.name} approved", then = reload) { send("PUT", "/api/admin/groups/${g.id}", JSONObject().put("approved", true)) } }
                LinkButton("Open") { go("group:${g.id}") }
                LinkButton("Delete", danger = true, enabled = !actions.busy) { deleteGroup = g }
            }
        }
        for (t in d.ideas) {
            any = true
            val sub = listOfNotNull(t.str("url"), t.str("description"), t.optJSONObject("by")?.str("name")?.let { "from $it" }).joinToString(" · ")
            QueueRow("Tool idea", t.optString("name"), sub) {
                SmallButton("Add to tools", !actions.busy) { actions.run("Added to Tools", then = reload) { send("POST", "/api/admin/tool-suggestions/${t.optString("id")}/accept", JSONObject()) } }
                LinkButton("Dismiss", danger = true, enabled = !actions.busy) { actions.run("Dismissed", then = reload) { send("DELETE", "/api/admin/tool-suggestions/${t.optString("id")}") } }
            }
        }
        val reports = s.optInt("reportsOpen"); val photos = s.optInt("photosPending"); val fb = s.optInt("feedbackNew")
        if (reports > 0) { any = true; QueueRow("Reported", "${plural(reports, "thing")} to review", null) { SmallButton("Review") { open("review") } } }
        if (photos > 0) { any = true; QueueRow("Photos", "${plural(photos, "profile photo")} to approve", null) { SmallButton("Review") { open("review") } } }
        if (fb > 0) { any = true; QueueRow("Feedback", plural(fb, "new message"), null) { SmallButton("Read") { open("feedback") } } }
        if (!any) Muted("Nothing waiting. 🎉")
    }
    deleteGroup?.let { g ->
        ConfirmDialog("Delete the group ${g.name}?", onDismiss = { deleteGroup = null }) { actions.run("Group deleted", then = reload) { send("DELETE", "/api/groups/${g.id}") } }
    }
}

/** Visitors: today, the last 7 days, and a bar for each of the last 30 days (people, not bots). */
@Composable
private fun VisitsCard(days: List<JSONObject>) {
    val c = site
    val last = days.last()
    val week = days.takeLast(7)
    val avg = week.sumOf { it.optInt("visitors") } / week.size.coerceAtLeast(1)
    val top = days.maxOf { it.optInt("visitors") }.coerceAtLeast(1)
    SiteCard(title = "Visitors", aside = { Muted("last 30 days", size = 12.sp) }) {
        Row(Modifier.fillMaxWidth()) {
            Stat(last.optInt("visitors"), "today", Modifier.weight(1f)) {}
            Stat(last.optInt("signedIn"), "signed in today", Modifier.weight(1f)) {}
            Stat(avg, "a day, last 7 days", Modifier.weight(1f)) {}
            Stat(last.optInt("views"), "pages today", Modifier.weight(1f)) {}
        }
        Row(Modifier.fillMaxWidth().height(80.dp).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            for ((i, day) in days.withIndex()) {
                val share = day.optInt("visitors").toFloat() / top
                Box(
                    Modifier.weight(1f).fillMaxHeight(share.coerceAtLeast(0.02f))
                        .background(if (i == days.lastIndex) c.gold else c.primary.copy(alpha = 0.7f), RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val first = days.first().optString("date")
            Muted(if (first.length >= 10) "${first.substring(5, 7).toInt()}/${first.substring(8).toInt()}" else first, size = 12.sp, modifier = Modifier.weight(1f))
            Muted("Today", size = 12.sp)
        }
    }
}

/** What's set up on the server, and what's wrong (the same checks as the site's Overview). */
@Composable
private fun SetupCard(s: JSONObject) {
    if (s.length() == 0) return
    val domains = s.optJSONArray("allowedDomains").strings()
    val items = listOf(
        if (s.optBoolean("signIn")) "ok" to "Google sign-in is configured." else "bad" to "Google sign-in is not configured.",
        if (domains.isNotEmpty()) "ok" to "Only these Google Workspace domains can sign in: ${domains.joinToString(", ")}" else "warn" to "Any Google account can sign in.",
        if (s.optInt("admins") > 0) "ok" to "${plural(s.optInt("admins"), "owner email")} configured." else "bad" to "No owners are set.",
        if (s.optBoolean("secureCookies")) "ok" to "Cookies are HTTPS-only." else "warn" to "Cookies are not marked Secure.",
        s.str("lastSnapshot")?.let { "ok" to "Latest automatic snapshot: ${it.removePrefix("db-").removeSuffix(".json")}." } ?: ("warn" to "No automatic snapshot yet."),
        "info" to "Event posting: ${mapOf("verified" to "admins and verified people", "everyone" to "any signed-in student", "admins" to "admins only")[s.optString("eventPosting")] ?: s.optString("eventPosting")}. School time zone: ${s.optString("tz")}.",
    )
    val problems = items.filter { it.first == "bad" || it.first == "warn" }
    if (problems.isNotEmpty()) SiteCard(title = "Needs fixing") { for ((lvl, t) in problems) SetupLine(lvl, t) }
    var open by rememberSaveable { mutableStateOf(false) }
    SiteCard(title = "Site settings", aside = { LinkButton(if (open) "Hide" else "Show") { open = !open } }) {
        if (open) for ((lvl, t) in items) SetupLine(lvl, t)
    }
}

@Composable
private fun SetupLine(level: String, text: String) {
    val c = site
    Row(Modifier.padding(vertical = 2.dp)) {
        val (mark, color) = when (level) { "ok" -> "✓" to c.ok; "bad" -> "✗" to c.danger; "warn" -> "!" to c.warnText; else -> "i" to c.muted }
        Text(mark, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(end = 8.dp))
        Small(text)
    }
}

// ---- Review: reported things and profile photos -------------------------------------------------------

private val KIND_NAMES = mapOf("event" to "Event", "post" to "Group post", "reply" to "Group reply", "poll" to "Poll", "study" to "Study session",
    "classwork" to "Class event", "plan" to "Lesson plan", "profile" to "Profile")
private val REASON_NAMES = mapOf("mean" to "Mean or bullying", "inappropriate" to "Inappropriate", "spam" to "Spam or nonsense",
    "private" to "Shares someone's private info", "other" to "Something else")

@Composable
private fun ReportItem(r: JSONObject, open: Boolean, actions: Actions, reload: () -> Unit) {
    val kind = r.optString("kind")
    val reports = r.optJSONArray("reports").list()
    var remove by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge(KIND_NAMES[kind] ?: kind, site.border, site.text)
            if (r.optBoolean("hidden")) { HGap(4.dp); KindBadge("test", "hidden") }
            HGap(); Strong(plural(reports.size, "report"), size = 14.sp)
        }
        Text(r.optString("summary"), fontSize = 15.sp, color = site.text, modifier = Modifier.padding(vertical = 2.dp))
        val a = r.optJSONObject("author")
        Muted(if (a != null) "By ${a.optString("name")} (${a.optString("email")})" else "By a former student", size = 13.sp)
        for (x in reports) Small("• ${REASON_NAMES[x.optString("reason")] ?: x.optString("reason")}${x.str("note")?.let { ": \"$it\"" } ?: ""} (${x.optString("by")})", color = site.muted)
        r.optJSONObject("resolved")?.let { Muted("${if (it.optString("action") == "kept") "Kept" else "Removed"} ${whenText(it.optLong("at"))}", size = 12.sp) }
        if (open) ButtonRow {
            SecondaryButton("Keep", !actions.busy) { actions.run("Kept", then = reload) { send("POST", "/api/admin/reports/${r.optString("id")}/keep", JSONObject()) } }
            SmallButton(if (kind == "profile") "Reset profile" else "Remove", !actions.busy) { remove = true }
        }
    }
    if (remove) ConfirmDialog(if (kind == "profile") "Reset this profile (name, avatar, bio…)?" else "Remove it for good?", yes = if (kind == "profile") "Reset" else "Remove", onDismiss = { remove = false }) {
        actions.run(if (kind == "profile") "Profile reset" else "Removed", then = reload) { send("POST", "/api/admin/reports/${r.optString("id")}/remove", JSONObject()) }
    }
}

@Composable
private fun PhotosCard(photos: List<JSONObject>, actions: Actions, reload: () -> Unit) {
    SiteCard(title = "Profile photos to approve") {
        for (p in photos) {
            val u = p.optJSONObject("user") ?: JSONObject()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                SitePicture(p.optString("pending"), u.optString("name"))
                HGap(12.dp)
                Column(Modifier.weight(1f)) {
                    Strong(u.optString("name"), size = 15.sp)
                    Muted(u.optString("email"), size = 13.sp)
                    ButtonRow {
                        SmallButton("Approve", !actions.busy) { actions.run("Approved", then = reload) { send("POST", "/api/admin/photos/${u.optString("id")}/approve", JSONObject()) } }
                        SecondaryButton("Reject", !actions.busy) { actions.run("Rejected", then = reload) { send("POST", "/api/admin/photos/${u.optString("id")}/reject", JSONObject()) } }
                    }
                }
            }
        }
    }
}

/** A picture from the site (signed in), or the person's initials while it loads or if it can't. */
@Composable
private fun SitePicture(path: String, name: String) {
    val context = LocalContext.current
    var img by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path) {
        img = SiteData.get(context).bytes(path)?.let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }
    }
    val bmp = img
    if (bmp != null) Image(bmp, contentDescription = "New photo from $name", modifier = Modifier.size(72.dp))
    else AvatarView(name, Avatar("", "gray"), 72.dp)
}

// ---- People ---------------------------------------------------------------------------------------------

private val PEOPLE_FILTERS = listOf("" to "Everyone", "students" to "Students", "teachers" to "Teachers", "admin" to "Admins", "verified" to "Verified",
    "locked" to "Locked", "seniors" to "Seniors", "inactive" to "Not seen in 30 days", "archived" to "Archived")

@Composable
private fun PeopleCard(d: AdminData, actions: Actions, reload: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var f by rememberSaveable { mutableStateOf("") }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val needle = q.trim().lowercase()
    val month = 30L * 86_400_000
    val shown = d.users.filter { u ->
        (needle.isEmpty() || "${u.name} ${u.fullName} ${u.email}".lowercase().contains(needle)) &&
            (if (f == "archived") u.archived != null else u.archived == null || f.isEmpty()) &&
            when (f) {
                "", "archived" -> true
                "admin" -> u.admin; "verified" -> u.verified; "locked" -> u.locked
                "inactive" -> System.currentTimeMillis() - u.lastSeen > month
                "seniors" -> u.grade == 12; "teachers" -> u.role == "teacher"; "students" -> u.role != "teacher"
                else -> true
            }
    }
    SiteCard(title = "People") {
        TextInput("Search by name or email", q, { q = it }, max = 80)
        SelectField("Show", f, PEOPLE_FILTERS, { f = it })
        Muted("${shown.size} of ${plural(d.users.size, "person").replace("persons", "people")}", size = 13.sp)
        if (shown.isEmpty()) Muted("No one matches.")
        for (u in shown) {
            Row(Modifier.fillMaxWidth().clickable { openId = u.id }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AvatarView(u.name, u.avatar, 40.dp); HGap(10.dp)
                Column(Modifier.weight(1f)) {
                    Strong(u.name, size = 15.sp)
                    Muted(u.email, size = 12.sp)
                    PersonBadges(u)
                }
                Muted(agoText(u.lastSeen), size = 12.sp)
            }
        }
    }
    d.users.firstOrNull { it.id == openId }?.let { u -> PersonDialog(u, d.me, actions, reload) { openId = null } }
}

@Composable
private fun PersonBadges(u: AdminUser) {
    val b = listOfNotNull(
        if (u.role == "teacher") (if (u.teacherPending) "teacher (waiting)" else "teacher") else null,
        if (u.owner) "owner" else null, if (u.admin && !u.owner) "admin" else null, if (u.verified) "verified" else null,
        if (u.locked) "locked" else null, if (u.archived != null) "archived" else null, if (u.o.str("pendingPhoto") != null) "photo to approve" else null,
    )
    if (b.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (x in b) if (x == "owner" || x == "admin") Badge(x) else Badge(x, site.border, site.text)
    }
}

/** One person: what we know, and everything an admin can do. */
@Composable
private fun PersonDialog(u: AdminUser, me: User, actions: Actions, reload: () -> Unit, onDismiss: () -> Unit) {
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var editing by remember { mutableStateOf(false) }
    val change = { body: JSONObject, message: String -> actions.run(message, then = reload) { send("PUT", "/api/admin/users/${u.id}", body) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(u.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AvatarView(u.name, u.avatar, 48.dp); HGap(10.dp)
                    Column { Small(u.email); PersonBadges(u) }
                }
                val details = listOfNotNull(
                    if (u.fullName.isNotEmpty() && u.fullName != u.name) "Google name: ${u.fullName}" else null,
                    u.o.str("pronouns"), u.grade?.let { "${it}th grade" }, plural(u.o.optInt("friends"), "friend"),
                    if (u.o.optBoolean("searchable", true)) null else "hidden from search",
                    "joined ${agoText(u.o.optLong("created"))}", "last seen ${agoText(u.lastSeen)}", "last signed in ${agoText(u.o.optLong("lastLogin"))}",
                )
                Muted(details.joinToString(" · "), size = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                u.o.str("bio")?.let { Small(it) }
                u.o.optJSONArray("interests").strings().takeIf { it.isNotEmpty() }?.let { Muted("Interests: ${it.joinToString(", ")}", size = 13.sp) }
                Gap(8.dp)
                if (u.archived != null) {
                    Notice("Archived at graduation; deleted unless you restore it.")
                    SmallButton("Restore account", !actions.busy) { change(JSONObject().put("archived", false), "${u.name} restored") }
                }
                if (u.owner && !me.owner) Muted("This person is a site owner. Only another owner can change their account.", size = 13.sp)
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (u.teacherPending) SmallButton("Approve as a teacher", !actions.busy) { change(JSONObject().put("teacherApproved", true), "${u.name} approved as a teacher") }
                    if (u.admin) Muted("Admins can always post events.", size = 13.sp)
                    else SecondaryButton(if (u.verified) "Unverify (stop posting events)" else "Verify (can post events for everyone)", !actions.busy) {
                        change(JSONObject().put("verified", !u.verified), if (u.verified) "${u.name} can no longer post events" else "${u.name} can now post events")
                    }
                    SecondaryButton("Edit profile", !actions.busy) { editing = true }
                    val to = if (u.role == "teacher") "student" else "teacher"
                    SecondaryButton(if (u.role == "teacher") "Make a student" else "Make a teacher", !actions.busy) {
                        confirm = "Make ${u.name} a $to? " + (if (to == "teacher") "Teachers only use Today and the groups they advise, and students can't find them." else "Students use the whole site.") to
                            { change(JSONObject().put("role", to), "${u.name} is now a $to") }
                    }
                    if (u.hasPhoto) SecondaryButton("Remove photo", !actions.busy) {
                        confirm = "Remove ${u.name}'s photo?" to { actions.run("Photo removed", then = reload) { send("DELETE", "/api/admin/users/${u.id}/photo") } }
                    }
                    SecondaryButton("Reset profile", !actions.busy) {
                        confirm = "Reset ${u.name}'s profile to their Google first name and last initial, and clear their avatar, pronouns, grade, bio and interests?" to
                            { change(JSONObject().put("reset", true), "Profile reset") }
                    }
                    SecondaryButton(if (u.locked) "Unlock profile" else "Lock profile", !actions.busy) {
                        change(JSONObject().put("profileLocked", !u.locked), if (u.locked) "Profile unlocked" else "Profile locked")
                    }
                    if (!u.owner && u.id != me.id) SecondaryButton(if (u.admin) "Remove admin" else "Make admin", !actions.busy) {
                        confirm = (if (u.admin) "Remove ${u.name}'s admin access?" else "Make ${u.name} an admin? They will be able to manage people, events, links and the calendar.") to
                            { change(JSONObject().put("admin", !u.admin), if (u.admin) "${u.name} is no longer an admin" else "${u.name} is now an admin") }
                    }
                    if (u.id != me.id && !(u.owner && !me.owner)) LinkButton("Remove account", danger = true, enabled = !actions.busy) {
                        confirm = "Remove ${u.name} (${u.email})? This deletes their account, classes and events." to
                            { actions.run("Removed", then = { onDismiss(); reload() }) { send("DELETE", "/api/admin/users/${u.id}") } }
                    }
                }
            }
        },
    )
    confirm?.let { (text, yes) -> ConfirmDialog(text, yes = "Yes", onDismiss = { confirm = null }) { yes() } }
    if (editing) EditPersonDialog(u, actions, reload) { editing = false }
}

@Composable
private fun EditPersonDialog(u: AdminUser, actions: Actions, reload: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(u.name) }
    var pronouns by remember { mutableStateOf(u.o.optString("pronouns")) }
    var grade by remember { mutableStateOf(u.grade?.toString() ?: "") }
    var bio by remember { mutableStateOf(u.o.optString("bio")) }
    var interests by remember { mutableStateOf(u.o.optJSONArray("interests").strings().joinToString(", ")) }
    FormDialog("Edit ${u.name}", busy = actions.busy, onDismiss = onDismiss, onSave = {
        actions.run("Profile saved", then = { onDismiss(); reload() }) {
            send("PUT", "/api/admin/users/${u.id}", JSONObject().put("name", name).put("pronouns", pronouns).put("grade", grade.toIntOrNull() ?: JSONObject.NULL)
                .put("bio", bio).put("interests", JSONArray(interests.split(",").map { it.trim() }.filter { it.isNotEmpty() })))
        }
    }) {
        TextInput("Display name", name, { name = it }, max = 40)
        TextInput("Pronouns", pronouns, { pronouns = it }, max = 20)
        SelectField("Grade", grade, listOf("" to "Not set", "9" to "9th", "10" to "10th", "11" to "11th", "12" to "12th"), { grade = it })
        TextInput("Bio", bio, { bio = it }, max = 160, lines = 3)
        TextInput("Interests (comma-separated, up to 5)", interests, { interests = it }, max = 140)
    }
}

// ---- lists edited in a dialog: announcements, countdowns, tools, links (each change saves the whole list) ----

private data class Field(val key: String, val label: String, val kind: String = "text", val max: Int = 200)

@Composable
private fun ListEditor(
    title: String, noun: String, items: List<JSONObject>, fields: List<Field>, blank: () -> JSONObject,
    actions: Actions, reload: () -> Unit, groupBy: ((JSONObject) -> String)? = null,
    row: @Composable (JSONObject) -> Unit, save: suspend SiteData.(List<JSONObject>) -> Unit,
) {
    var list by remember(items) { mutableStateOf(items) }
    var editing by remember { mutableStateOf<Int?>(null) } // -1: a new one
    var removing by remember { mutableStateOf<Int?>(null) }
    val commit = { next: List<JSONObject>, message: String ->
        actions.run(message, then = { list = next; if (!Demo.on) reload() }) { save(next) }
    }
    SiteCard(title = title, aside = { SmallButton("Add") { editing = -1 } }) {
        if (list.isEmpty()) Muted("No ${noun}s yet.")
        var lastGroup: String? = null
        list.forEachIndexed { i, item ->
            val g = groupBy?.invoke(item)
            if (g != null && g != lastGroup) { Gap(4.dp); Text(g, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = site.muted); lastGroup = g }
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                row(item)
                Row {
                    LinkButton("↑", enabled = i > 0 && !actions.busy) { commit(list.toMutableList().apply { add(i - 1, removeAt(i)) }, "Moved") }
                    LinkButton("↓", enabled = i < list.lastIndex && !actions.busy) { commit(list.toMutableList().apply { add(i + 1, removeAt(i)) }, "Moved") }
                    LinkButton("Edit") { editing = i }
                    LinkButton("Remove", danger = true, enabled = !actions.busy) { removing = i }
                }
            }
            if (i < list.lastIndex) Divider()
        }
    }
    editing?.let { i ->
        val start = if (i < 0) blank() else list[i]
        val values = remember(i) { mutableStateMapOf<String, Any>().apply { for (f in fields) put(f.key, if (f.kind == "check") start.optBoolean(f.key) else start.optString(f.key)) } }
        FormDialog(if (i < 0) "Add $noun" else "Edit $noun", saveText = "Save", busy = actions.busy, onDismiss = { editing = null }, onSave = {
            val item = JSONObject(start.toString())
            for (f in fields) item.put(f.key, values[f.key])
            val next = list.toMutableList().apply { if (i < 0) add(item) else set(i, item) }
            editing = null
            commit(next, if (i < 0) "Added" else "Saved")
        }) {
            for (f in fields) when (f.kind) {
                "date" -> DateField(f.label, values[f.key] as String, { values[f.key] = it })
                "check" -> CheckRow(f.label, values[f.key] as Boolean) { values[f.key] = it }
                "long" -> TextInput(f.label, values[f.key] as String, { values[f.key] = it }, max = f.max, lines = 3)
                else -> TextInput(f.label, values[f.key] as String, { values[f.key] = it }, max = f.max)
            }
        }
    }
    removing?.let { i ->
        ConfirmDialog("Remove this $noun?", yes = "Remove", onDismiss = { removing = null }) { commit(list.filterIndexed { j, _ -> j != i }, "Removed") }
    }
}

// ---- Blocked words ----------------------------------------------------------------------------------------

@Composable
private fun WordsCard(saved: List<String>, actions: Actions, reload: () -> Unit) {
    var words by remember(saved) { mutableStateOf(saved) }
    var add by rememberSaveable { mutableStateOf("") }
    val commit = { next: List<String>, message: String ->
        actions.run(message, then = { words = next; add = ""; if (!Demo.on) reload() }) {
            send("PUT", "/api/admin/notices", JSONObject().put("blockedWords", JSONArray(next)))
        }
    }
    SiteCard(title = "Blocked words") {
        Muted("Words people can't use in names, events, posts and the like, on top of the built-in list. Matching ignores capitals and spacing tricks.", size = 13.sp)
        if (words.isEmpty()) Muted("No extra words yet.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (w in words) Row(
                Modifier.background(site.border, RoundedCornerShape(50)).padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Small(w)
                TextButton(onClick = { commit(words - w, "\"$w\" unblocked") }, enabled = !actions.busy) { Text("×", color = site.danger) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextInput("Add words (comma-separated)", add, { add = it }, max = 200, modifier = Modifier.weight(1f))
            HGap()
            SmallButton("Block", add.isNotBlank() && !actions.busy) {
                val more = add.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                commit(words + more, if (more.size == 1) "\"${more[0]}\" blocked" else "Words blocked")
            }
        }
    }
}

// ---- Feedback inbox ---------------------------------------------------------------------------------------

private val FB_TYPES = mapOf("bug" to "🐞 Something's broken", "idea" to "💡 Idea", "question" to "❓ Question", "other" to "💬 Other")

@Composable
private fun FeedbackInbox(inbox: List<JSONObject>, actions: Actions, reload: () -> Unit) {
    var f by rememberSaveable { mutableStateOf("open") }
    val shown = inbox.filter { x -> val s = x.optString("status"); if (f == "open") s != "done" else f.isEmpty() || s == f }
    var delete by remember { mutableStateOf<String?>(null) }
    SiteCard(title = "Feedback") {
        SelectField("Show", f, listOf("open" to "Open", "new" to "New", "seen" to "Seen", "done" to "Done", "" to "All"), { f = it })
        Muted("${shown.size} shown", size = 13.sp)
        if (shown.isEmpty()) Muted(if (f == "open") "All caught up. 🎉" else "Nothing here.")
        for (x in shown) {
            val id = x.optString("id")
            val status = x.optString("status")
            var reply by rememberSaveable(id) { mutableStateOf("") }
            Divider()
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Strong(FB_TYPES[x.optString("type")] ?: x.optString("type"), size = 15.sp, modifier = Modifier.weight(1f))
                    val c = site
                    when (status) { "done" -> Badge("done", c.ok, c.card); "seen" -> Badge("seen", c.primary, c.onPrimary); else -> Badge(status) }
                }
                Text(x.optString("message"), fontSize = 15.sp, color = site.text)
                val from = x.optJSONObject("from")
                Muted((if (from != null) "${from.optString("name")} (${from.optString("email")})" else "Former student") + " · ${whenText(x.optLong("created"))}" +
                    (x.str("page")?.let { " · from $it" } ?: ""), size = 12.sp)
                for (r in x.optJSONArray("replies").list()) Column(Modifier.padding(start = 12.dp, top = 4.dp)) {
                    Small("${r.optString("by")} · ${whenText(r.optLong("at"))}", color = site.muted)
                    Small(r.optString("text"))
                }
                if (from != null) {
                    TextInput("Write a reply. They see it on their Feedback page.", reply, { reply = it }, max = 2000, lines = 2)
                    ButtonRow {
                        SmallButton("Send reply", reply.isNotBlank() && !actions.busy) {
                            actions.run("Reply sent", then = { reply = ""; reload() }) { send("POST", "/api/admin/feedback/$id/reply", JSONObject().put("text", reply)) }
                        }
                        if (status != "seen") SecondaryButton(if (status == "done") "Reopen" else "Mark seen", !actions.busy) {
                            actions.run(then = reload) { send("PUT", "/api/admin/feedback/$id", JSONObject().put("status", "seen")) }
                        }
                        if (status != "done") SecondaryButton("Done", !actions.busy) { actions.run(then = reload) { send("PUT", "/api/admin/feedback/$id", JSONObject().put("status", "done")) } }
                        LinkButton("Delete", danger = true, enabled = !actions.busy) { delete = id }
                    }
                }
            }
        }
    }
    delete?.let { id -> ConfirmDialog("Delete this feedback?", onDismiss = { delete = null }) { actions.run(then = reload) { send("DELETE", "/api/admin/feedback/$id") } } }
}
