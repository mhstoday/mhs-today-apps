package app.mhstoday.phone.ui.site

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.Friend
import app.mhstoday.phone.data.Person
import app.mhstoday.phone.data.SiteData
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import app.mhstoday.shared.Api
import app.mhstoday.shared.Bell
import app.mhstoday.shared.SchoolClass
import app.mhstoday.shared.SimpleMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class FriendsData(
    val me: User, val classes: Map<String, SchoolClass>, val friends: List<Friend>, val incoming: List<Person>, val outgoing: List<Person>, val suggestions: List<Person>,
)

private val LEVELS = listOf("full" to "Classes + lunch", "lunch" to "Lunch only", "none" to "Nothing")
private fun pretty(code: String) = if (code.length > 5) "${code.take(5)}-${code.drop(5)}" else code

/** Friends (friends.js): your code, add by code or name, requests, where friends are, what each can see. */
@Composable
fun FriendsScreen(snap: Snapshot, go: (String) -> Unit) {
    val context = LocalContext.current
    val cal = snap.calendar
    val loader = rememberLoader(snap.signedIn) {
        coroutineScope {
            val me = async { User.from(obj("/api/me").optJSONObject("user")) ?: throw SiteData.NotSignedIn() }
            val f = async { obj("/api/friends") }
            val c = async { Bell.classesFromJson(obj("/api/classes")) }
            val s = async { maybe { obj("/api/friends/suggestions").optJSONArray("suggestions")?.objects()?.map(Person::from) } ?: emptyList() }
            val fr = f.await()
            FriendsData(me.await(), c.await(), fr.optJSONArray("friends")?.objects()?.map(Friend::from) ?: emptyList(),
                fr.optJSONArray("incoming")?.objects()?.map(Person::from) ?: emptyList(), fr.optJSONArray("outgoing")?.objects()?.map(Person::from) ?: emptyList(), s.await())
        }
    }
    // where friends are changes through the day: a fresh "now" every 30 seconds, as the site does
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); nowMs = System.currentTimeMillis() } }
    val actions = rememberActions()
    val reload = { loader.reload() }
    val d = loader.value
    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        item { PageTitle("Friends") }
        if (d.incoming.isNotEmpty() || d.outgoing.isNotEmpty()) item {
            SiteCard(title = "Requests") {
                for (r in d.incoming) PersonRow(r, "wants to be friends") {
                    SmallButton("Accept", !actions.busy) { actions.run("You and ${r.name} are friends", then = reload) { send("POST", "/api/friends/${r.id}/accept", JSONObject()) } }
                    HGap(4.dp)
                    SecondaryButton("Decline", !actions.busy) { actions.run("Request declined", then = reload) { send("DELETE", "/api/friends/${r.id}") } }
                }
                for (r in d.outgoing) PersonRow(r, "Request sent. Waiting for them to accept") {
                    LinkButton("Cancel", danger = true) { actions.run("Request cancelled", then = reload) { send("DELETE", "/api/friends/${r.id}") } }
                }
            }
        }
        item {
            SiteCard(title = "My friends") {
                if (d.friends.isEmpty()) Muted("No friends yet. Search for someone's name, or share your code.")
                val now = cal?.let { SimpleMode.schoolNow(it.tz, snap.offsetMs, nowMs) }
                val bell = cal?.let { Bell(it) }
                d.friends.forEachIndexed { i, f ->
                    if (i > 0) Divider()
                    FriendCard(f, d.classes, cal, bell, now, actions, reload)
                }
            }
        }
        item { AddFriendCard(d.me.friendCode, context, actions, reload) }
        if (d.suggestions.isNotEmpty()) item {
            SiteCard(title = "People you may know") {
                for (s in d.suggestions) PersonRow(s, listOfNotNull(
                    if (s.mutual > 0) "${s.mutual} mutual friend${if (s.mutual == 1) "" else "s"}" else null,
                    if (s.sharedClasses > 0) (if (s.sharedClasses == 1) "In one of your classes" else "In ${s.sharedClasses} of your classes") else null,
                ).joinToString(" · ")) {
                    SmallButton("Add friend", !actions.busy) { actions.run("Request sent to ${s.name}", then = reload) { send("POST", "/api/friends/request", JSONObject().put("id", s.id)) } }
                    LinkButton("Hide") { actions.run(then = reload) { send("POST", "/api/friends/suggestions/${s.id}/hide", JSONObject()) } }
                }
            }
        }
    }
}

@Composable
private fun PersonRow(p: Person, sub: String?, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        AvatarView(p.name, p.avatar, 36.dp); HGap(10.dp)
        Column(Modifier.weight(1f)) {
            Strong(p.name + (p.grade?.let { " · ${it}th grade" } ?: ""), size = 15.sp)
            if (!sub.isNullOrEmpty()) Muted(sub, size = 13.sp)
        }
        actions()
    }
}

@Composable
private fun FriendCard(
    f: Friend, mine: Map<String, SchoolClass>, cal: app.mhstoday.shared.SchoolCalendar?, bell: Bell?, now: app.mhstoday.shared.SchoolNow?,
    actions: Actions, reload: () -> Unit,
) {
    var profile by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(Modifier.clickable { profile = true }, verticalAlignment = Alignment.CenterVertically) {
            AvatarView(f.name, f.avatar, 44.dp); HGap(10.dp)
            Column {
                Strong(f.name, size = 16.sp, color = site.link)
                val sub = listOfNotNull(f.pronouns.ifEmpty { null }, f.grade?.let { "${it}th grade" }).joinToString(" · ")
                if (sub.isNotEmpty()) Muted(sub, size = 13.sp)
            }
        }
        if (cal != null && bell != null && now != null) {
            val (text, muted) = friendNow(f, cal, bell, now)
            Text(text, fontSize = 14.sp, color = if (muted) site.muted else site.text)
            val day = cal.dayInfo(now.date)
            if (day.schoolDay && day.dayLetter != null) {
                val theirs = f.lunchOn(day.dayLetter)
                val myLunch = Bell.lunchFor(mine, day.dayLetter)
                if (theirs != null) Text(
                    "Today: " + if (myLunch == theirs) "Same lunch as you ($theirs)" else "$theirs Lunch",
                    fontSize = 14.sp, color = if (myLunch == theirs) site.ok else site.muted,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SelectField("They see", f.myLevel, LEVELS, { v ->
                actions.run("${f.name} can now see: ${LEVELS.first { it.first == v }.second.lowercase()}", then = reload) {
                    send("PUT", "/api/friends/${f.id}", JSONObject().put("level", v))
                }
            }, Modifier.weight(1f))
            HGap()
            ReportLink("profile", f.id, "${f.name}'s profile", actions)
            LinkButton("Remove", danger = true) { remove = true }
        }
    }
    if (remove) ConfirmDialog("Remove ${f.name} from your friends?", "Remove", { remove = false }) {
        actions.run("${f.name} removed", then = reload) { send("DELETE", "/api/friends/${f.id}") }
    }
    if (profile) AlertDialog(
        onDismissRequest = { profile = false },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarView(f.name, f.avatar, 56.dp); HGap(12.dp)
                Column {
                    Text(f.name)
                    val sub = listOfNotNull(f.pronouns.ifEmpty { null }, f.grade?.let { "${it}th grade" }).joinToString(" · ")
                    if (sub.isNotEmpty()) Muted(sub, size = 14.sp)
                }
            }
        },
        text = {
            Column {
                if (f.bio.isNotEmpty()) Text(f.bio)
                if (f.interests.isNotEmpty()) FlowRow { for (i in f.interests) { Badge(i, site.border, site.text); HGap(4.dp) } }
                if (f.bio.isEmpty() && f.interests.isEmpty()) Muted("They haven't filled in their profile yet.")
            }
        },
        confirmButton = { TextButton(onClick = { profile = false }) { Text("Close") } },
    )
}

@Composable
private fun AddFriendCard(code: String?, context: Context, actions: Actions, reload: () -> Unit) {
    val scope = rememberCoroutineScope()
    var myCode by rememberSaveable { mutableStateOf(code ?: "") }
    var friendCode by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<String?>(null) }
    var codeError by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<Pair<List<Person>, Boolean>?>(null) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var newCode by remember { mutableStateOf(false) }

    fun search() = scope.launch {
        try {
            val r = actions.data.send("POST", "/api/friends/search", JSONObject().put("q", query)) as JSONObject
            results = (r.optJSONArray("results")?.objects()?.map(Person::from) ?: emptyList()) to r.optBoolean("more")
            searchError = null
        } catch (e: Exception) { searchError = e.message }
    }

    SiteCard(title = "Add a friend") {
        if (myCode.isNotEmpty()) {
            Small("Your friend code")
            Strong(pretty(myCode), size = 22.sp)
            ButtonRow {
                SecondaryButton("Copy code") { copy(context, pretty(myCode)); actions.toast("Copied") }
                SecondaryButton("Share invite link") {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "${Api.BASE}/friends.html?code=$myCode"), "Share your invite link"))
                }
                LinkButton("Get a new code") { newCode = true }
            }
            Divider()
        }
        Small("Add by their code")
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextInput("Friend code", friendCode, { friendCode = it; found = null; codeError = null }, max = 20, modifier = Modifier.weight(1f)); HGap()
            SmallButton("Find", friendCode.isNotBlank()) {
                scope.launch {
                    try { found = (actions.data.send("POST", "/api/friends/lookup", JSONObject().put("code", friendCode)) as JSONObject).optString("name"); codeError = null }
                    catch (e: Exception) { codeError = e.message; found = null }
                }
            }
        }
        codeError?.let { Notice(it, error = true) }
        found?.let { name ->
            Notice("Send a friend request to $name?") {
                LinkButton("Send") {
                    actions.run(then = { friendCode = ""; found = null; reload() }) {
                        val r = send("POST", "/api/friends/request", JSONObject().put("code", friendCode)) as? JSONObject
                        val text = if (r?.optString("status") == "friends") "You and ${r.optString("name")} are now friends" else "Request sent to ${r?.optString("name") ?: name}"
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { actions.toast(text) }
                    }
                }
                LinkButton("Cancel") { found = null }
            }
        }
        Divider()
        Small("Or search by name")
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextInput("Name", query, { query = it }, max = 60, modifier = Modifier.weight(1f)); HGap()
            SmallButton("Search", query.trim().length >= 2) { search() }
        }
        searchError?.let { Notice(it, error = true) }
        results?.let { (list, more) ->
            if (list.isEmpty()) Muted("No one found. They may have turned off name search, so ask for their friend code.", size = 13.sp)
            for (p in list) PersonRow(p, null) {
                when (p.status ?: "none") {
                    "friends" -> Muted("Friends", size = 13.sp)
                    "requested" -> Muted("Request sent", size = 13.sp)
                    "incoming" -> SmallButton("Accept", !actions.busy) { actions.run("You and ${p.name} are friends", then = { reload(); search() }) { send("POST", "/api/friends/${p.id}/accept", JSONObject()) } }
                    else -> SecondaryButton("Add friend", !actions.busy) { actions.run("Request sent to ${p.name}", then = { reload(); search() }) { send("POST", "/api/friends/request", JSONObject().put("id", p.id)) } }
                }
            }
            if (more) Muted("More people match. Add a last name to narrow it down.", size = 13.sp)
        }
    }
    if (newCode) ConfirmDialog("Get a new code? Your old code and invite links will stop working. Current friends are not affected.", "New code", { newCode = false }) {
        actions.run("New code ready") { myCode = (send("POST", "/api/me/friend-code", JSONObject()) as JSONObject).optString("friendCode", myCode) }
    }
}

private fun copy(context: Context, text: String) =
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("MHS Today", text))
