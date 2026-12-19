package app.mhstoday.phone.ui.site

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.SiteData
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---- Links (links.js): tools, then the important links by category, and suggesting a tool -------------

private data class LinkItem(val title: String, val url: String, val description: String)
private data class LinksData(val signedIn: Boolean, val admin: Boolean, val tools: List<LinkItem>, val links: List<Pair<String, List<LinkItem>>>)

@Composable
fun LinksScreen(snap: Snapshot, go: (String) -> Unit) {
    val loader = rememberLoader(snap.signedIn) {
        coroutineScope {
            val tools = async { arr("/api/tools").objects().map { LinkItem(it.optString("name"), it.optString("url"), it.optString("description")) } }
            val links = async { arr("/api/links").objects() }
            val me = async { if (snap.signedIn) maybe { User.from(obj("/api/me").optJSONObject("user")) } else null }
            val grouped = LinkedHashMap<String, MutableList<LinkItem>>()
            for (l in links.await()) grouped.getOrPut(l.optString("category")) { mutableListOf() } += LinkItem(l.optString("title"), l.optString("url"), l.optString("description"))
            val u = me.await()
            LinksData(u != null, u?.admin == true, tools.await(), grouped.map { it.key to it.value })
        }
    }
    val actions = rememberActions()
    val d = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        item { PageTitle("Links", "Tools and important school links") }
        item {
            SiteCard(title = "Tools") {
                if (d.tools.isEmpty()) Muted(if (d.admin) "No tools yet. Add some on the Admin page at mhstoday.com." else "No tools yet. Suggest one below!")
                for (t in d.tools) LinkTile(t, actions)
            }
        }
        for ((category, items) in d.links) item { SiteCard(title = category) { for (l in items) LinkTile(l, actions) } }
        if (d.signedIn) item { SuggestToolCard(actions) }
    }
}

@Composable
private fun LinkTile(l: LinkItem, actions: Actions) {
    val context = LocalContext.current
    val c = site
    val host = runCatching { Uri.parse(l.url).host?.removePrefix("www.") }.getOrNull()
    Column(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .border(1.dp, c.border, RoundedCornerShape(10.dp))
            .clickable(enabled = l.url.isNotEmpty()) {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.url))) } catch (_: Exception) { actions.toast("No app can open that link") }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Strong(l.title, size = 15.sp, color = if (l.url.isNotEmpty()) c.link else c.text)
        val sub = l.description.ifEmpty { host ?: "" }
        if (sub.isNotEmpty()) Muted(sub, size = 13.sp)
        if (l.url.isEmpty()) { Gap(2.dp); Badge("Coming soon", c.border, c.text) }
    }
}

@Composable
private fun SuggestToolCard(actions: Actions) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    SiteCard(title = "Suggest a tool") {
        Muted("Know a tool that should be here? Admins take a look at every idea.", size = 13.sp)
        TextInput("Name", name, { name = it }, max = 60)
        TextInput("Web address (optional, https://…)", url, { url = it }, max = 300)
        TextInput("What it does (optional)", description, { description = it }, max = 200)
        SmallButton("Send idea", name.isNotBlank() && !actions.busy) {
            actions.run("Thanks! An admin will take a look.", then = { name = ""; url = ""; description = "" }) {
                send("POST", "/api/tools/suggestions", JSONObject().put("name", name).put("url", url).put("description", description))
            }
        }
    }
}

// ---- Feedback (feedback.js): send a bug, idea or question; see what you sent and the answers ------------

private val FEEDBACK_TYPES = listOf("bug" to "🐞 Something's broken", "idea" to "💡 An idea", "question" to "❓ A question", "other" to "💬 Something else")
private val FEEDBACK_STATUS = mapOf("new" to "Sent", "seen" to "Seen", "done" to "Done")

private data class FeedbackReply(val by: String, val at: Long, val text: String)
private data class FeedbackItem(val id: String, val type: String, val message: String, val created: Long, val status: String, val unread: Boolean, val replies: List<FeedbackReply>)

private fun whenText(ms: Long) = SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(ms))

@Composable
fun FeedbackScreen(snap: Snapshot, go: (String) -> Unit) {
    val loader = rememberLoader(snap.signedIn) {
        if (!snap.signedIn) throw SiteData.NotSignedIn()
        arr("/api/feedback").objects().map { f ->
            FeedbackItem(
                f.optString("id"), f.optString("type"), f.optString("message"), f.optLong("created"), f.optString("status"), f.optBoolean("unread"),
                f.optJSONArray("replies")?.objects()?.map { FeedbackReply(it.optString("by"), it.optLong("at"), it.optString("text")) } ?: emptyList(),
            )
        }
    }
    val actions = rememberActions()
    var type by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    val list = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (list == null) return@Page
        item { PageTitle("Feedback", "Found a bug? Have an idea? Tell us.") }
        item {
            SiteCard(title = "Send feedback") {
                for ((v, label) in FEEDBACK_TYPES) Row(Modifier.fillMaxWidth().clickable { type = v }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = type == v, onClick = { type = v }); Text(label, fontSize = 15.sp, color = site.text)
                }
                TextInput("What's up?", message, { message = it }, max = 2000, lines = 4)
                SmallButton("Send", type.isNotEmpty() && message.trim().length >= 3 && !actions.busy) {
                    actions.run("Thanks! We got it.", then = { type = ""; message = ""; loader.reload() }) {
                        send("POST", "/api/feedback", JSONObject().put("type", type).put("message", message).put("page", "/app"))
                    }
                }
            }
        }
        item {
            SiteCard(title = "What you've sent") {
                if (list.isEmpty()) Muted("Nothing yet. We'd love to hear from you.")
                list.forEachIndexed { i, f ->
                    if (i > 0) Divider()
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Strong(FEEDBACK_TYPES.firstOrNull { it.first == f.type }?.second ?: f.type, size = 15.sp, modifier = Modifier.weight(1f))
                            if (f.unread) { Badge("New reply"); HGap(4.dp) }
                            val s = site
                            when (f.status) {
                                "done" -> Badge(FEEDBACK_STATUS["done"]!!, s.ok, s.card)
                                "seen" -> Badge(FEEDBACK_STATUS["seen"]!!, s.primary, s.onPrimary)
                                else -> Badge(FEEDBACK_STATUS[f.status] ?: f.status, s.border, s.text)
                            }
                        }
                        Text(f.message, fontSize = 15.sp, color = site.text)
                        Muted(whenText(f.created), size = 12.sp)
                        for (r in f.replies) Column(
                            Modifier.padding(start = 12.dp, top = 6.dp).fillMaxWidth()
                                .border(1.dp, site.border, RoundedCornerShape(8.dp)).padding(8.dp),
                        ) {
                            Small("${r.by} · ${whenText(r.at)}", color = site.muted)
                            Text(r.text, fontSize = 14.sp, color = site.text)
                        }
                    }
                }
            }
        }
    }
}

