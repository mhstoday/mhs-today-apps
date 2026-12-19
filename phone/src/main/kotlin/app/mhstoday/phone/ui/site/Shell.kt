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
                    onClick = { go(key) },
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

/** More: the rest of the app (the site's "More" sheet). */
@Composable
fun MoreScreen(snap: Snapshot, go: (String) -> Unit) {
    Page(null) {
        item { PageTitle("More") }
        item {
            SiteCard {
                MoreRow("Friends", "Where your friends are, requests, your friend code") { go("friends") }
                Divider()
                MoreRow("Groups", "Clubs, sports and student groups: boards, polls, events") { go("groups") }
                Divider()
                MoreRow("Lunch", "Today's menu and who shares your lunch") { go("lunch") }
                Divider()
                MoreRow("Links", "Tools and important school links") { go("links") }
                Divider()
                MoreRow("Simple mode", "A big clock and the time left, offline too") { go("simple") }
                Divider()
                MoreRow("Profile", "Your profile, privacy and calendar links") { go("profile") }
                Divider()
                MoreRow("My classes", "Your classes by color block, and your lunch") { go("classes") }
                Divider()
                MoreRow("Feedback", "Report a bug, share an idea, see the answers") { go("feedback") }
            }
        }
        item {
            SiteCard(title = "This app") {
                MoreRow("Simple mode options", "What Simple mode shows, its colors") { go("options") }
                Divider()
                MoreRow("Widget options", "The home-screen widget") { go("widget-options") }
                Divider()
                MoreRow(if (snap.signedIn) "Account" else "Sign in", if (snap.signedIn) "Signed in as ${snap.userName ?: "you"} · update now, sign out" else "See your own classes") { go("account") }
            }
        }
        item {
            SiteCard {
                Muted("Lesson plans and the Admin page are still on mhstoday.com.", size = 13.sp)
                Muted("MHS Today ${BuildConfig.VERSION_NAME} · an independent student project · not endorsed by MHS", size = 12.sp)
            }
        }
    }
}

@Composable
private fun MoreRow(title: String, sub: String, onClick: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp).widthIn(max = 720.dp)) {
        Strong(title, size = 16.sp)
        Muted(sub, size = 13.sp)
    }
