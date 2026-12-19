package app.mhstoday.phone.ui.site

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.mhstoday.phone.data.User
import app.mhstoday.phone.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.BuildConfig
import app.mhstoday.phone.data.Avatar

/** The site's line icons (ICONS in app.js), drawn the same way: 24×24, 2px strokes. */
private val ICON_PATHS = mapOf(
    "today" to "M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z",
    "events" to "M4 5h16v15H4z M4 10h16 M8 3v4 M16 3v4",
    "calendar" to "M4 5h16v15H4z M4 10h16 M8 3v4 M16 3v4 M8 14h2 M14 14h2 M8 17h2",
    "assignments" to "M9 11l3 3 8-8 M20 12v7a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1h11",
    "more" to "M4 6h16 M4 12h16 M4 18h16",
    "account" to "M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4 M10 17l5-5-5-5 M15 12H3",
    "simple" to "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M12 7v5l3 2",
)
private val icons = HashMap<String, ImageVector>()

fun siteIcon(name: String): ImageVector = icons.getOrPut(name) {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(ICON_PATHS[name] ?: ICON_PATHS.getValue("more")).toNodes(),
        fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}

/** The tabs at the bottom: as on the site's phone layout. Signed out, only Today (and Simple mode, Sign in). */
fun tabsFor(signedIn: Boolean): List<Pair<String, String>> = if (signedIn)
    listOf("today" to "Today", "assignments" to "Assignments", "events" to "Events", "calendar" to "Calendar", "more" to "More")
else listOf("today" to "Today", "simple" to "Simple", "account" to "Sign in")

/** A site page in the frame: the blue bar on top (MHS Today, you), the tabs below. */
@Composable
fun SiteFrame(snap: Snapshot, tab: String, go: (String) -> Unit, content: @Composable () -> Unit) {
    val c = site
    var more by remember { mutableStateOf(false) }
    if (more) MoreSheet(snap, go) { more = false }
    Scaffold(
        containerColor = c.bg,
        topBar = {
            Row(
                Modifier.fillMaxWidth().background(c.nav).statusBarsPadding().height(52.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // the site's M, as in its top bar
                Image(painterResource(R.drawable.logo_m), contentDescription = null, modifier = Modifier.size(width = 36.dp, height = 28.dp).clickable { go("today") })
                Spacer(Modifier.size(8.dp))
                Text("MHS Today", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f).clickable { go("today") })
                if (snap.signedIn) Row(Modifier.clickable { go("profile") }, verticalAlignment = Alignment.CenterVertically) {
                    AvatarView(snap.userName, Avatar("", "gold"), 30.dp)
                } else Text("Sign in", color = Color.White, fontSize = 15.sp, modifier = Modifier.clickable { go("account") }.padding(8.dp))
            }
        },
        bottomBar = {
            NavigationBar(containerColor = c.card, tonalElevation = 0.dp) {
                for ((key, label) in tabsFor(snap.signedIn)) NavigationBarItem(
                    selected = key == tab,
                    onClick = { if (key == "more") more = true else go(key) },
                    icon = { Icon(siteIcon(key), contentDescription = null, modifier = Modifier.size(22.dp)) },
                    label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = c.link, selectedTextColor = c.link, indicatorColor = c.border,
                        unselectedIconColor = c.muted, unselectedTextColor = c.muted,
                    ),
                )
            }
        },
    ) { padding -> Box(Modifier.padding(padding)) { content() } }
}

@Composable
private fun Box(modifier: Modifier, contentAlignment: Alignment = Alignment.TopStart, content: @Composable () -> Unit) =
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = contentAlignment) { content() }

/** More: the rest of the app, in a sheet that slides up (the site's "More" sheet on phones). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreSheet(snap: Snapshot, go: (String) -> Unit, onDismiss: () -> Unit) {
    val c = site
    // admins get the Admin page too (the saved copy of /api/me answers at once)
    val me = rememberLoader(snap.signedIn) { if (snap.signedIn) maybe { User.from(obj("/api/me").optJSONObject("user")) } else null }
    val open = { to: String -> onDismiss(); go(to) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.card, contentColor = c.text) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            MoreRow("Friends", "Where your friends are, requests, your friend code") { open("friends") }
            MoreRow("Groups", "Clubs, sports and student groups: boards, polls, events") { open("groups") }
            MoreRow("Lunch", "Today's menu and who shares your lunch") { open("lunch") }
            MoreRow("Links", "Tools and important school links") { open("links") }
            MoreRow("Profile", "Your profile, privacy and calendar links") { open("profile") }
            MoreRow("My classes", "Your classes by color block, and your lunch") { open("classes") }
            MoreRow("Feedback", "Report a bug, share an idea, see the answers") { open("feedback") }
            if (me.value?.admin == true) MoreRow("Admin", "People, reports, announcements, links, feedback") { open("admin") }
            Gap(8.dp); Divider(); Gap(8.dp)
            MoreRow("Simple mode", "A big clock and the time left, offline too") { open("simple") }
            MoreRow("Simple mode options", "What Simple mode shows, its colors") { open("options") }
            MoreRow("Widget options", "The home-screen widget") { open("widget-options") }
            MoreRow(if (snap.signedIn) "Account" else "Sign in", if (snap.signedIn) "Signed in as ${snap.userName ?: "you"} · update now, sign out" else "See your own classes") { open("account") }
            Gap(10.dp)
            Muted("MHS Today ${BuildConfig.VERSION_NAME} · an independent student project · not endorsed by MHS", size = 12.sp)
        }
    }
}

@Composable
private fun MoreRow(title: String, sub: String, onClick: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp).widthIn(max = 720.dp)) {
        Strong(title, size = 16.sp)
        Muted(sub, size = 13.sp)
    }
