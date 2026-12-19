package app.mhstoday.phone.ui.site

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.data.Friend
import app.mhstoday.phone.data.Lunch
import app.mhstoday.phone.data.User
import app.mhstoday.phone.data.objects
import app.mhstoday.shared.Bell
import app.mhstoday.shared.SchoolClass
import app.mhstoday.shared.SimpleMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private data class LunchPeople(val me: User?, val classes: Map<String, SchoolClass>, val friends: List<Friend>)

/** Lunch (lunch.js): the day's menu, your lunch time, and which friends share it. */
@Composable
fun LunchScreen(snap: Snapshot, go: (String) -> Unit) {
    val cal = snap.calendar
    val context = LocalContext.current
    val now = cal?.let { SimpleMode.schoolNow(it.tz, snap.offsetMs) }
    val today = now?.date?.toString() ?: todayIso()
    var viewDate by rememberSaveable { mutableStateOf<String?>(null) }
    val people = rememberLoader(snap.signedIn) {
        coroutineScope {
            val me = User.from(obj("/api/me").optJSONObject("user"))
            if (me == null) LunchPeople(null, emptyMap(), emptyList()) else {
                val c = async { Bell.classesFromJson(obj("/api/classes")) }
                val f = async { maybe { obj("/api/friends").optJSONArray("friends")?.objects()?.map(Friend::from) } ?: emptyList() }
                LunchPeople(me, c.await(), f.await())
            }
        }
    }
    if (cal == null) { Page(null) { item { Muted("Connect to the internet once to get the school calendar.", Modifier.padding(32.dp)) } }; return }
    val todayInfo = cal.dayInfo(now!!.date)
    val shown = viewDate ?: if (todayInfo.schoolDay) today else Fmt.nextSchoolDay(cal, today) ?: today
    val v = cal.dayInfo(Fmt.date(shown)!!)
    val bell = remember(cal) { Bell(cal) }
    val menu = rememberLoader(shown) { Lunch.from(obj("/api/lunch?date=$shown")) }
    Page(menu, onSignIn = { go("account") }) {
        item {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                Text("Lunch · ${Fmt.longDay(shown)}", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = site.text)
                if (viewDate == null && shown != today) Muted("No school today: this is the next school day.", size = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (v.schoolDay) {
                        v.dayLetter?.let { Badge("Day $it", site.primary, site.onPrimary); HGap() }
                        Muted(Fmt.scheduleTitle(v.scheduleType, bell))
                    } else Muted(Fmt.noSchool(v))
                }
                Gap(6.dp)
                val prev = Fmt.nextSchoolDay(cal, shown, -1); val next = Fmt.nextSchoolDay(cal, shown, 1)
                DayNav(prev?.let { { viewDate = if (it == today) null else it } }, next?.let { { viewDate = if (it == today) null else it } },
                    if (viewDate != null) ({ viewDate = null }) else null)
            }
        }
        item {
            SiteCard(title = "My lunch") {
                val p = people.value
                when {
                    p == null -> Muted(people.error ?: "Loading…")
                    p.me == null -> LinkButton("Sign in to see your lunch time and who you eat with") { go("account") }
                    !v.schoolDay || v.dayLetter == null -> Muted(if (v.schoolDay) "The day letter isn't set, so your lunch can't be worked out." else "No school this day.")
                    else -> {
                        val lunch = Bell.lunchFor(p.classes, v.dayLetter)
                        val t = lunch?.let { bell.lunchTimes(v.scheduleType, it) }
                        if (lunch == null || t == null) LinkButton("Pick your A, B or C lunch on My classes") { go("classes") }
                        else {
                            Text("$lunch Lunch · ${Fmt.time(t.start)} – ${Fmt.time(t.end)}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = site.text)
                            val buddies = p.friends.filter { it.lunchOn(v.dayLetter) == lunch }.map { it.name }
                            Muted(if (buddies.isNotEmpty()) "With ${buddies.joinToString(", ")}" else "None of your friends share this lunch.")
                        }
                    }
                }
            }
        }
        item {
            SiteCard(title = "Menu") {
                val l = menu.value ?: return@SiteCard
                if (!l.available) Muted(when (l.error) {
                    "not-configured" -> "The lunch menu is not set up on this site."
                    "unavailable" -> "The menu service couldn't be reached. Try again in a few minutes."
                    else -> "No lunch menu is posted for this day."
                }) else for (s in l.sections) Column(Modifier.padding(bottom = 6.dp)) {
                    s.title?.let { Strong(it, size = 16.sp) }
                    for (it in s.items) Text((if (it.kind == "note") "" else "• ") + it.name, fontSize = 14.sp, color = if (it.kind == "note") site.muted else site.text)
                }
                l.source?.let { src ->
                    LinkButton("From the high school lunch menu (Health-e Pro) ↗") {
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src))) } catch (_: Exception) {}
                    }
                    Muted("Prices and items can change.", size = 12.sp)
                }
            }
        }
    }
}
