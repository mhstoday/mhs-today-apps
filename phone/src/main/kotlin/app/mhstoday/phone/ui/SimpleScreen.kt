package app.mhstoday.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.mhstoday.common.Snapshot
import app.mhstoday.shared.Bell
import app.mhstoday.shared.ScheduleRow
import app.mhstoday.shared.SimpleMode
import app.mhstoday.shared.SimpleState
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Simple mode on the phone, as on the site: the date and day letter, a big clock, the block you're in,
 * a second-by-second countdown and what's next, then the day's bell schedule.
 */
@Composable
fun SimpleScreen(snap: Snapshot, onOptions: () -> Unit, onAccount: () -> Unit, onHome: () -> Unit) {
    val o = snap.options
    val fg = foreground(o.theme)
    val accent = accentColor(o.accent, o.theme)
    val calendar = snap.calendar

    // the clock, ticking just after each second starts (as the site does), and right away on return
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { nowMs = System.currentTimeMillis() }
    LaunchedEffect(snap.offsetMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000 - Math.floorMod(nowMs + snap.offsetMs, 1000L) + 15)
        }
    }

    Box(Modifier.fillMaxSize().background(background(o.theme)).safeDrawingPadding()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    // back to the rest of the app (Today, Assignments, Events…)
                    OutlinedButton(onClick = onHome) { Text("‹ MHS Today", color = fg) }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = onOptions) { Text("Options", color = fg) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = onAccount) { Text(if (snap.signedIn) "Account" else "Sign in", color = fg) }
                }
            }
            if (calendar == null) {
                item {
                    Column(Modifier.padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("MHS Today", color = accent, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (snap.syncing) "Getting the school calendar…" else "Connect to the internet once to get the school calendar.",
                            color = fg, textAlign = TextAlign.Center,
                        )
                    }
                }
                return@LazyColumn
            }
            val mode = SimpleMode(calendar, snap.classes, o.h24)
            val st = mode.state(SimpleMode.schoolNow(calendar.tz, snap.offsetMs, nowMs))

            item { Spacer(Modifier.height(36.dp)) }
            if (o.date) item { Text(dateLine(st), color = fg.copy(alpha = 0.75f), fontSize = 20.sp, textAlign = TextAlign.Center) }
            item { Clock(st, o.h24, o.seconds, fg) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    st.block?.let { b -> Bell.BLOCK_COLORS[b]?.let { Dot(Color(it), 14.dp); Spacer(Modifier.width(10.dp)) } }
                    Text(st.title, color = accent, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
            st.left?.let { left ->
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 12.dp)) {
                        Text(
                            if (o.minutes) SimpleMode.minutesText(left) else SimpleMode.countdown(left),
                            color = fg, fontSize = if (left >= 60) 56.sp else 68.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                        )
                        Text(st.leftLabel, color = fg.copy(alpha = 0.8f), fontSize = 18.sp)
                    }
                }
            }
            val next = st.next
            if (next != null && (o.next || !st.day.schoolDay)) {
                item { Text(next, color = fg.copy(alpha = 0.85f), fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp)) }
            }
            if (o.schedule && st.schedule.isNotEmpty()) {
                item {
                    Text(
                        "Today · ${st.scheduleName}", color = fg.copy(alpha = 0.8f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 32.dp, bottom = 8.dp),
                    )
                }
                items(st.schedule) { row -> Row(Modifier.widthIn(max = 480.dp).fillMaxWidth()) { ScheduleRowView(row, mode, accent, fg) } }
            }
            item { Status(snap, fg) }
        }
    }
}

private val DATE = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

private fun dateLine(st: SimpleState) = st.now.date.format(DATE) + (st.day.dayLetter?.let { " · Day $it" } ?: "")

@Composable
private fun Clock(st: SimpleState, h24: Boolean, seconds: Boolean, fg: Color) {
    val secs = Math.round(st.now.minutes * 60)
    val hhmm = Bell.fromMinutes((secs / 60).toDouble())
    val (hm, ampm) = if (h24) hhmm.replace(Regex("^0(?=\\d:)"), "") to "" else Bell.formatTime(hhmm).split(" ").let { it[0] to it[1] }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            if (seconds) "$hm:${(secs % 60).toString().padStart(2, '0')}" else hm,
            color = fg, fontSize = if (seconds) 64.sp else 84.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        )
        if (ampm.isNotEmpty()) Text(" $ampm", color = fg.copy(alpha = 0.8f), fontSize = 24.sp, modifier = Modifier.padding(bottom = 14.dp))
    }
}

@Composable
private fun Dot(color: Color, size: androidx.compose.ui.unit.Dp) = Box(Modifier.size(size).background(color, CircleShape))

@Composable
private fun ScheduleRowView(row: ScheduleRow, mode: SimpleMode, accent: Color, fg: Color) {
    val alpha = if (row.done && !row.now) 0.45f else 1f
    val color = (if (row.now) accent else fg).copy(alpha = alpha)
    Row(
        Modifier.fillMaxWidth()
            .background(if (row.now) accent.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(22.dp)) { row.block?.let { b -> Bell.BLOCK_COLORS[b]?.let { Dot(Color(it).copy(alpha = alpha), 12.dp) } } }
        Text("${mode.fmtTime(row.start)} – ${mode.fmtTime(row.end)}", color = color.copy(alpha = 0.8f * alpha), fontSize = 14.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(172.dp))
        Column {
            Text(row.name, color = color, fontSize = 16.sp, fontWeight = if (row.now) FontWeight.Bold else FontWeight.Normal)
            row.note?.let { Text(it, color = fg.copy(alpha = 0.6f * alpha), fontSize = 13.sp) }
        }
    }
}

@Composable
private fun Status(snap: Snapshot, fg: Color) {
    val text = when {
        snap.syncing -> "Updating…"
        snap.offline && snap.lastSync > 0 -> "Offline · saved ${ago(snap.lastSync)}"
        snap.offline -> "Offline"
        snap.signInEnded -> "Your session ended · sign in again for your classes"
        snap.signedIn && snap.classes.isEmpty() -> "Signed in · add your classes on mhstoday.com"
        snap.signedIn -> "Your classes · only you see them"
        else -> "School bell schedule · sign in for your classes"
    }
    Text(text, color = fg.copy(alpha = 0.6f), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 28.dp, bottom = 16.dp))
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
