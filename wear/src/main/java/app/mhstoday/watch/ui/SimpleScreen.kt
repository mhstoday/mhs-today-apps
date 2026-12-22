package app.mhstoday.watch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.mhstoday.common.Snapshot
import app.mhstoday.shared.Bell
import app.mhstoday.shared.ScheduleRow
import app.mhstoday.shared.SimpleMode
import app.mhstoday.shared.SimpleState
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Simple mode on the watch: the date and day letter, a big clock, the block you're in, a smooth
 * second-by-second countdown and what's next; scroll down for the day's bell schedule.
 */
@Composable
fun SimpleScreen(snap: Snapshot, onOptions: () -> Unit, onAccount: () -> Unit) {
    val calendar = snap.calendar
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 1)
    val accent = accentColor(snap.options.accent)
    val fg = Color.White

    // the school's clock, ticking just after each second starts, as the site does
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    // straight back to the right time when the app comes back on screen (not the time it was left at)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { nowMs = System.currentTimeMillis() }
    LaunchedEffect(snap.offsetMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            val school = nowMs + snap.offsetMs
            delay(1000 - Math.floorMod(school, 1000L) + 15)
        }
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        ScalingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxWidth().background(themeBackground(snap.options.theme)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (calendar == null) {
                item { Text("MHS Today", color = accent, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                item {
                    Text(
                        if (snap.syncing) "Getting the school calendar…" else "Connect to the internet once to get the school calendar.",
                        textAlign = TextAlign.Center, color = fg,
                    )
                }
                item { Button(onClick = onAccount, label = { Text("Sign in & sync") }) }
                return@ScalingLazyColumn
            }
            val mode = SimpleMode(calendar, snap.classes, snap.options.h24)
            val now = SimpleMode.schoolNow(calendar.tz, snap.offsetMs, nowMs)
            val st = mode.state(now)
            val o = snap.options

            item {
                if (o.date) Text(
                    dateLine(st), fontSize = 13.sp, color = fg.copy(alpha = 0.75f), textAlign = TextAlign.Center,
                )
            }
            item { Clock(st, o.h24, o.seconds, fg) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    st.block?.let { b -> Bell.BLOCK_COLORS[b]?.let { BlockDot(Color(it)); Box(Modifier.width(6.dp)) } }
                    Text(
                        st.title, color = accent, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { contentDescription = st.title },
                    )
                }
            }
            st.left?.let { left ->
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (o.minutes) SimpleMode.minutesText(left) else SimpleMode.countdown(left),
                            fontSize = if (left >= 60) 28.sp else 34.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1, softWrap = false,
                        )
                        Text(st.leftLabel, fontSize = 12.sp, color = fg.copy(alpha = 0.8f))
                    }
                }
            }
            // no more school today: when it's back and your first class then (as the phone widgets say it)
            val back = mode.backLines(st)
            if (back != null) {
                item { Text(back.first, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = fg, textAlign = TextAlign.Center) }
                back.second?.let { item { Text(it, fontSize = 13.sp, color = fg.copy(alpha = 0.85f), textAlign = TextAlign.Center) } }
            } else if ((o.next || !st.day.schoolDay) && st.next != null) {
                item { Text(st.next!!, fontSize = 13.sp, color = fg.copy(alpha = 0.85f), textAlign = TextAlign.Center) }
            }

            if (o.schedule && st.schedule.isNotEmpty()) {
                item { ListHeader { Text("Today · ${st.scheduleName}", color = fg.copy(alpha = 0.8f)) } }
                for (row in st.schedule) item { ScheduleRowView(row, mode, accent, fg) }
            }

            item { StatusLine(snap, fg) }
            item {
                Button(
                    onClick = onOptions, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(), label = { Text("Options") },
                )
            }
            item {
                Button(
                    onClick = onAccount, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    label = { Text(if (snap.signedIn) "Account" else "Sign in") },
                )
            }
        }
    }
}

private val DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

private fun dateLine(st: SimpleState) =
    st.now.date.format(DATE) + (st.day.dayLetter?.let { " · Day $it" } ?: "")

@Composable
private fun Clock(st: SimpleState, h24: Boolean, seconds: Boolean, fg: Color) {
    val secs = Math.round(st.now.minutes * 60) // seconds since midnight
    val hhmm = Bell.fromMinutes((secs / 60).toDouble())
    val (hm, ampm) = if (h24) hhmm.replace(Regex("^0(?=\\d:)"), "") to "" else Bell.formatTime(hhmm).split(" ").let { it[0] to it[1] }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            if (seconds) "$hm:${(secs % 60).toString().padStart(2, '0')}" else hm,
            fontSize = if (seconds) 30.sp else 40.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1, softWrap = false,
        )
        if (ampm.isNotEmpty()) Text(" $ampm", fontSize = 14.sp, color = fg.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun BlockDot(color: Color) {
    Box(Modifier.size(10.dp).background(color, CircleShape))
}

@Composable
private fun ScheduleRowView(row: ScheduleRow, mode: SimpleMode, accent: Color, fg: Color) {
    val alpha = if (row.done && !row.now) 0.45f else 1f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (row.now) accent.copy(alpha = 0.22f) else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(14.dp)) { row.block?.let { b -> Bell.BLOCK_COLORS[b]?.let { BlockDot(Color(it).copy(alpha = alpha)) } } }
        Column {
            Text(
                "${mode.fmtTime(row.start)} – ${mode.fmtTime(row.end)}",
                fontSize = 11.sp, color = (if (row.now) accent else fg).copy(alpha = 0.75f * alpha),
            )
            Text(
                row.name, fontSize = 13.sp, color = (if (row.now) accent else fg).copy(alpha = alpha),
                fontWeight = if (row.now) FontWeight.Bold else FontWeight.Normal,
            )
            row.note?.let { Text(it, fontSize = 11.sp, color = fg.copy(alpha = 0.6f * alpha)) }
        }
    }
}

@Composable
private fun StatusLine(snap: Snapshot, fg: Color) {
    val text = when {
        snap.syncing -> "Updating…"
        snap.offline && snap.lastSync > 0 -> "Offline · saved ${ago(snap.lastSync)}"
        snap.offline -> "Offline"
        snap.signInEnded -> "Signed out by the site · sign in again for your classes"
        snap.signedIn && snap.classes.isEmpty() -> "Signed in · add your classes on mhstoday.com"
        snap.signedIn -> "Your classes · only you see them"
        else -> "School bell schedule · sign in for your classes"
    }
    Text(text, fontSize = 11.sp, color = fg.copy(alpha = 0.6f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
}

fun ago(ms: Long): String {
    val mins = (System.currentTimeMillis() - ms) / 60_000
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "$mins min ago"
        mins < 48 * 60 -> "${mins / 60} h ago"
        else -> "${mins / (24 * 60)} days ago"
    }
}

/** The site's Simple mode colors (style.css, sm-accent-*). */
fun accentColor(accent: String): Color = when (accent) {
    "blue" -> Color(0xFF7CB7FF)
    "green" -> Color(0xFF6EE7A0)
    "pink" -> Color(0xFFFF8FC7)
    "plain" -> Color.White
    else -> Color(0xFFFFD84D)
}

fun themeBackground(theme: String): Color = if (theme == "dark") Color(0xFF0B1636) else Color.Black
