package app.mhstoday.phone.ui.site

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Repo
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.Avatar
import app.mhstoday.phone.data.SchoolCal
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import app.mhstoday.phone.data.str
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

private data class Feed(val key: String, val name: String, val contains: String, val url: String)
private data class ProfileData(val user: User, val feeds: List<Feed>?, val feedsBoth: Boolean, val schoolCals: List<SchoolCal>, val schoolCalsOn: Boolean)

private val CAL_PARTS = listOf("" to ("Everything in one calendar" to "School days, classes and assignments, events and clubs together."),
    "school" to ("School days" to "Each day's letter and hours, and days off."),
    "classes" to ("Classes & assignments" to "Tests, assignments, lesson plans, to-dos and study sessions."),
    "events" to ("Events & clubs" to "Your events and your groups' events."))

private fun feedsOf(o: JSONObject): List<Feed>? {
    val url = o.str("url") ?: return null
    val parts = o.optJSONObject("parts")
    return CAL_PARTS.mapNotNull { (key, names) ->
        val f = if (key.isEmpty()) o else parts?.optJSONObject(key) ?: return@mapNotNull null
        Feed(key, if (key.isNotEmpty()) f.str("name")?.removePrefix("MHS Today · ") ?: names.first else names.first, f.str("contains") ?: names.second, f.str("url") ?: url)
    }
}

/** Your profile (account.js): profile, privacy, calendar links, school calendars, and your account. */
@Composable
fun ProfileScreen(snap: Snapshot, go: (String) -> Unit) {
    val context = LocalContext.current
    val loader = rememberLoader(snap.signedIn) {
        coroutineScope {
            val me = async { User.from(obj("/api/me").optJSONObject("user")) ?: throw app.mhstoday.phone.data.SiteData.NotSignedIn() }
            val feeds = async { maybe { obj("/api/me/calendar") } }
            val sc = async { maybe { obj("/api/me/school-calendars") } }
            val f = feeds.await(); val s = sc.await()
            ProfileData(me.await(), f?.let { feedsOf(it) }, f?.optBoolean("bothInUse") == true,
                s?.optJSONArray("calendars")?.objects()?.map { SchoolCal(it.optString("id"), it.optString("label"), it.optString("name"), it.optBoolean("on"), it.optInt("events"), it.has("updated") && !it.isNull("updated")) } ?: emptyList(),
                s?.optBoolean("enabled") == true)
        }
    }
    val actions = rememberActions()
    val reload = { loader.reload() }
    val d = loader.value
    var section by rememberSaveable { mutableStateOf("profile") }
    // the name and the section chips, on top of every section (My classes too, which is the My classes page's form)
    val header: LazyListScope.() -> Unit = header@{
        val u = d?.user ?: return@header
        item {
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                AvatarView(u.name, u.avatar, 56.dp); HGap(12.dp)
                Column {
                    Strong(u.name, size = 22.sp)
                    Muted(listOfNotNull(u.pronouns.ifEmpty { null }, u.grade?.let { "${it}th grade" }).joinToString(" · ").ifEmpty { "Your profile" })
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val tabs = listOfNotNull("profile" to "Profile", "classes" to "My classes", if (u.teacher) null else "privacy" to "Privacy", "calendar" to "Calendar", "account" to "Account")
                for ((k, label) in tabs) FilterChip(selected = section == k, onClick = { section = k }, label = { Text(label) })
            }
        }
    }
    if (section == "classes") { ClassesScreen(snap, go, header); return }
    Page(loader, onSignIn = { go("account") }) {
        if (d == null) return@Page
        val u = d.user
        header()
        when (section) {
            "privacy" -> item { PrivacyCard(u, actions, reload) }
            "calendar" -> {
                item { CalendarLinksCard(d, context, actions, reload) }
                if (d.schoolCalsOn && d.schoolCals.isNotEmpty()) item {
                    SiteCard(title = "School calendars") {
                        Muted("What the school's own calendars have shows on Today and Calendar. Turn off the ones you don't want.", size = 13.sp)
                        for (c in d.schoolCals) CheckRow("${c.label} · ${c.name}" + if (c.updated) " · ${c.events} coming up" else " · not loaded yet", c.on) { on ->
                            val off = d.schoolCals.filter { if (it.id == c.id) !on else !it.on }.map { it.id }
                            actions.run("${c.label} calendar ${if (on) "on" else "off"}", then = reload) { send("PUT", "/api/me/school-calendars", JSONObject().put("off", JSONArray(off))) }
                        }
                    }
                }
                item { SiteCard(title = "Notifications") { Muted("Reminders come from the site's notifications, which work in a browser (mhstoday.com → Profile → Notifications). The app can't get them without a change on the site.", size = 13.sp) } }
            }
            "account" -> item { AccountCard(u, actions, go) }
            else -> item { ProfileCard(u, actions, reload) }
        }
    }
}

@Composable
private fun ProfileCard(u: User, actions: Actions, reload: () -> Unit) {
    var name by remember(u) { mutableStateOf(u.name) }
    var pronouns by remember(u) { mutableStateOf(u.pronouns) }
    var grade by remember(u) { mutableStateOf(u.grade?.toString() ?: "") }
    var bio by remember(u) { mutableStateOf(u.bio) }
    var interests by remember(u) { mutableStateOf(u.interests.joinToString(", ")) }
    var color by remember(u) { mutableStateOf(u.avatar.color) }
    var emoji by remember(u) { mutableStateOf(u.avatar.emoji) }
    SiteCard(title = "Profile") {
        if (u.profileLocked) Notice("An admin has locked your profile, so it can't be changed right now.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvatarView(name, Avatar(emoji, color), 48.dp); HGap(10.dp)
            Muted(if (u.teacher) "This is how students and other teachers see you." else "This is how friends see you.", size = 13.sp)
        }
        TextInput(if (u.teacher) "Display name (shown to students in your classes and groups)" else "Name (shown to friends)", name, { name = it }, max = 60)
        Small("Color")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((k, hex) in AVATAR_COLORS) Box(
                Modifier.size(32.dp).background(Color(hex), CircleShape).border(if (k == color) 3.dp else 0.dp, if (k == color) site.text else Color.Transparent, CircleShape)
                    .clickable(enabled = !u.profileLocked) { color = k },
            )
        }
        Small("Picture")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (e in listOf("") + AVATAR_EMOJIS) Box(
                Modifier.size(36.dp).background(if (e == emoji) site.border else Color.Transparent, CircleShape).clickable(enabled = !u.profileLocked) { emoji = e },
                contentAlignment = Alignment.Center,
            ) { Text(e.ifEmpty { "Aa" }, fontSize = if (e.isEmpty()) 13.sp else 20.sp, color = site.text) }
        }
        Muted("A profile photo can be uploaded on mhstoday.com (an admin approves it).", size = 12.sp)
        TextInput("Pronouns (optional)", pronouns, { pronouns = it }, max = 30)
        if (!u.teacher) SelectField("Grade", grade, listOf("" to "Not set", "9" to "9th", "10" to "10th", "11" to "11th", "12" to "12th"), { grade = it })
        TextInput("Bio (optional, shown to friends and groups) · ${bio.codePointCount(0, bio.length)}/160", bio, { if (it.codePointCount(0, it.length) <= 160) bio = it }, max = 400, lines = 2)
        TextInput("Interests (up to 5, separated by commas)", interests, { interests = it }, max = 140)
        SmallButton("Save profile", enabled = !u.profileLocked && !actions.busy && name.isNotBlank()) {
            val list = interests.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (list.size > 5) { actions.toast("Pick up to 5 interests."); return@SmallButton }
            actions.run("Profile saved", then = reload) {
                send("PUT", "/api/me", JSONObject().put("name", name).put("grade", grade.ifEmpty { JSONObject.NULL }).put("bio", bio)
                    .put("pronouns", pronouns).put("interests", JSONArray(list)).put("avatar", JSONObject().put("color", color).put("emoji", emoji)))
            }
        }
    }
}

@Composable
private fun PrivacyCard(u: User, actions: Actions, reload: () -> Unit) {
    fun put(body: JSONObject, done: String) = actions.run(done, then = reload) { send("PUT", "/api/me", body) }
    SiteCard(title = "Privacy") {
        SwitchRow("Share my schedule with friends", u.shareSchedule) { put(JSONObject().put("shareSchedule", it), if (it) "Friends can see your schedule" else "Your schedule is hidden from all friends") }
        SelectField("What friends see", u.shareDefault, listOf("full" to "Classes + lunch", "lunch" to "Lunch only", "none" to "Nothing"), { v ->
            put(JSONObject().put("shareDefault", v), "Friends now see ${mapOf("full" to "classes + lunch", "lunch" to "lunch only", "none" to "nothing")[v]} unless you picked something else for them")
        })
        Muted("Used for every friend, unless you pick something else for them on the site's Friends page.", size = 12.sp)
        SwitchRow("People can find me by name", u.searchable) { put(JSONObject().put("searchable", it), if (it) "People can find you by name" else "You no longer show up in name search") }
        Strong("People you may know", size = 15.sp)
        SwitchRow("Show me people I may know", u.suggestShow) { put(JSONObject().put("suggest", JSONObject().put("show", it)), if (it) "You'll see people you may know" else "People you may know is hidden") }
        SwitchRow("Suggest me to friends of my friends", u.suggestViaFriends) { put(JSONObject().put("suggest", JSONObject().put("viaFriends", it)), "Saved") }
        SwitchRow("Suggest me to people in two or more of my classes", u.suggestViaClasses) { put(JSONObject().put("suggest", JSONObject().put("viaClasses", it)), "Saved") }
        if (u.hiddenSuggestions > 0) Row(verticalAlignment = Alignment.CenterVertically) {
            Muted("You hid ${u.hiddenSuggestions} ${if (u.hiddenSuggestions == 1) "person" else "people"} from your suggestions.", Modifier.weight(1f), size = 13.sp)
            LinkButton("Show them again") { actions.run("People you hid can be suggested again", then = reload) { send("DELETE", "/api/friends/suggestions/hidden") } }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 15.sp, color = site.text, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }

@Composable
private fun CalendarLinksCard(d: ProfileData, context: Context, actions: Actions, reload: () -> Unit) {
    SiteCard(title = "Calendar links") {
        val feeds = d.feeds
        if (feeds == null) {
            Muted("Your MHS Today calendar in Google, iPhone or any calendar app.", size = 13.sp)
            SmallButton("Get my calendar links", !actions.busy) { actions.run(then = reload) { send("POST", "/api/me/calendar", JSONObject()) } }
            return@SiteCard
        }
        if (d.feedsBoth) Notice("Your calendar app is fetching both option 1 and option 2, so things show up twice. Remove one of them in your calendar app.", error = true)
        Small("Option 1: one calendar with everything (simplest).")
        FeedRow(feeds.first(), context)
        Small("Option 2: separate calendars instead, each with its own color. Not together with option 1, or everything shows up twice.")
        for (f in feeds.drop(1)) FeedRow(f, context)
        Muted("Keep the links private: anyone who has one can see what's in it. Google Calendar adds a calendar from a link on a computer (Other calendars → From URL); then it shows in the phone app too.", size = 12.sp)
        var renew by remember { mutableStateOf(false) }
        var off by remember { mutableStateOf(false) }
        ButtonRow {
            LinkButton("Make new links") { renew = true }
            LinkButton("Turn off", danger = true) { off = true }
        }
        if (renew) ConfirmDialog("Make new links? The old ones stop working, so calendars using them stop updating.", "Make new links", { renew = false }) {
            actions.run("New links made", then = reload) { send("POST", "/api/me/calendar", JSONObject()) }
        }
        if (off) ConfirmDialog("Turn off your calendar links? Calendars that use them stop updating. You can get new links any time.", "Turn off", { off = false }) {
            actions.run("Calendar links turned off", then = reload) { send("DELETE", "/api/me/calendar") }
        }
    }
}

@Composable
private fun FeedRow(f: Feed, context: Context) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Strong(f.name, size = 15.sp)
        Muted(f.contains, size = 12.sp)
        ButtonRow {
            SecondaryButton("Copy link") {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Calendar link", f.url))
            }
            SecondaryButton("Open in a calendar app") {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(f.url.replace(Regex("^https?:"), "webcal:")))) } catch (_: Exception) {
                    android.widget.Toast.makeText(context, "No calendar app here can subscribe to a link. Copy it instead.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

@Composable
private fun AccountCard(u: User, actions: Actions, go: (String) -> Unit) {
    val context = LocalContext.current
    SiteCard(title = "Account") {
        SecondaryButton("Sign in, sign out, update now") { go("account") }
        Gap(8.dp)
        Strong("Delete my account", size = 15.sp, color = site.danger)
        Muted(if (u.teacher) "Removes your classes, your lesson plans and your events for good. You can always sign in again to start over."
            else "Removes your profile, classes, friends and everything you added, for good. You can always sign in again to start over.", size = 13.sp)
        var confirm by rememberSaveable { mutableStateOf("") }
        TextInput("Type DELETE to confirm", confirm, { confirm = it }, max = 10)
        SmallButton("Delete my account", enabled = confirm.trim().uppercase() == "DELETE" && !actions.busy) {
            actions.run("Account deleted") {
                send("DELETE", "/api/me")
                Repo.get(context).sessionEnded()
            }
        }
    }
}

