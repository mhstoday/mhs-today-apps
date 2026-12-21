package app.mhstoday.phone.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mhstoday.common.Options
import app.mhstoday.common.Repo
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.auth.GoogleSignIn
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch

/** A settings-style page: a Back button and a title over a scrolling column. */
@Composable
fun Page(title: String, onBack: () -> Unit, theme: String, content: @Composable ColumnScope.() -> Unit) {
    val fg = foreground(theme)
    Column(
        Modifier.fillMaxSize().background(background(theme)).safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, // on a tablet the page sits in the middle, not at the left edge
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("‹ Back", color = fg) }
            Text(title, color = fg, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
            content()
        }
    }
}

@Composable
private fun Heading(text: String, theme: String) =
    Text(text, color = foreground(theme).copy(alpha = 0.7f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))

@Composable
private fun Toggle(label: String, checked: Boolean, theme: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = foreground(theme), fontSize = 17.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Choice(label: String, values: List<Pair<String, String>>, selected: String, theme: String, onPick: (String) -> Unit) {
    Text(label, color = foreground(theme), fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((value, name) in values) FilterChip(selected = value == selected, onClick = { onPick(value) }, label = { Text(name) })
    }
}

private val ACCENTS = listOf("gold" to "Gold", "blue" to "Blue", "green" to "Green", "pink" to "Pink", "plain" to "Plain")
private val THEMES = listOf("black" to "Black", "dark" to "Dark blue", "light" to "Light")

/** Simple mode's options, as on the site; [app] adds the ones only the app has (schedule, keep awake). */
@Composable
private fun OptionFields(o: Options, theme: String, app: Boolean, onChange: (Options) -> Unit) {
    Heading("Show", theme)
    Toggle("What's next", o.next, theme) { onChange(o.copy(next = it)) }
    if (app) Toggle("Today's schedule", o.schedule, theme) { onChange(o.copy(schedule = it)) }
    Toggle("Date and day letter", o.date, theme) { onChange(o.copy(date = it)) }
    Toggle("Seconds on the clock", o.seconds, theme) { onChange(o.copy(seconds = it)) }
    Toggle("24-hour clock", o.h24, theme) { onChange(o.copy(h24 = it)) }
    Toggle("Time left in minutes only", o.minutes, theme) { onChange(o.copy(minutes = it)) }
    if (app) Toggle("Keep the screen on", o.keepAwake, theme) { onChange(o.copy(keepAwake = it)) }
    if (app) {
        Heading("Class timer", theme)
        Toggle("Show class and time left", o.liveTimer, theme) { onChange(o.copy(liveTimer = it)) }
        Text(
            "While it's on, a notification (a Live Update on Android 16) names your class and counts down to the bell, " +
                "on the lock screen and the status bar. It is off until you turn it on.",
            color = foreground(theme).copy(alpha = 0.7f), fontSize = 14.sp,
        )
    }
    Heading("Look", theme)
    Choice("Background", THEMES, o.theme, theme) { onChange(o.copy(theme = it)) }
    Choice("Color", ACCENTS, o.accent, theme) { onChange(o.copy(accent = it)) }
    Spacer(Modifier.height(16.dp))
    OutlinedButton(onClick = { onChange(Options()) }) { Text("Reset", color = foreground(theme)) }
}

@Composable
fun OptionsScreen(snap: Snapshot, repo: Repo, onWidgetOptions: () -> Unit, onBack: () -> Unit) {
    val theme = snap.options.theme
    Page("Options", onBack, theme) {
        OptionFields(snap.options, theme, app = true) { repo.setOptions(it) }
        HorizontalDivider(Modifier.padding(vertical = 20.dp))
        Text("Home-screen widget", color = foreground(theme), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(
            if (snap.widgetFollowsApp) "Uses these options" else "Has its own options",
            color = foreground(theme).copy(alpha = 0.7f), fontSize = 15.sp,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onWidgetOptions) { Text("Widget options", color = foreground(theme)) }
    }
}

/** The widget's options: the app's ("Same as the app", the default), or its own. Also the widget's Edit screen. */
@Composable
fun WidgetOptionsScreen(snap: Snapshot, repo: Repo, onBack: () -> Unit, backLabel: String? = null) {
    val theme = snap.options.theme
    Page("Widget options", onBack, theme) {
        Toggle("Same as the app", snap.widgetFollowsApp, theme) { repo.setWidgetFollowsApp(it) }
        if (snap.widgetFollowsApp) {
            Text(
                "The widget follows the app's Options. Turn this off to choose different ones for the widget.",
                color = foreground(theme).copy(alpha = 0.7f), fontSize = 15.sp,
            )
        } else {
            OptionFields(snap.ownWidgetOptions, theme, app = false) { repo.setWidgetOptions(it) }
        }
        if (backLabel != null) {
            Spacer(Modifier.height(20.dp))
            Button(onClick = onBack) { Text(backLabel) }
        }
    }
}

/**
 * Sign in, sign out and update. MHS Today signs in with Google only, which can't happen inside an app,
 * so the app borrows a session from a browser where you're signed in.
 */
@Composable
fun AccountScreen(snap: Snapshot, repo: Repo, onBack: () -> Unit) {
    val theme = snap.options.theme
    val fg = foreground(theme)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var session by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun link(value: String) {
        busy = true
        scope.launch {
            message = when (val r = repo.link(value)) {
                is Repo.LinkResult.Linked -> { session = ""; "Signed in as ${r.name}" }
                is Repo.LinkResult.Failed -> r.message
            }
            busy = false
        }
    }

    Page(if (snap.signedIn) "Account" else "Sign in", onBack, theme) {
        message?.let { Text(it, color = accentColor(snap.options.accent, theme), fontSize = 16.sp, modifier = Modifier.padding(bottom = 12.dp)) }
        if (snap.signedIn) {
            Text("Signed in as ${snap.userName ?: "you"}", color = fg, fontSize = 18.sp)
            Text(
                if (snap.classes.isEmpty()) "No classes yet: add them on mhstoday.com (Profile → My classes)."
                else "Showing your ${snap.classes.size} classes and lunch. Only you see them.",
                color = fg.copy(alpha = 0.75f), fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp),
            )
        } else {
            if (snap.signInEnded) Text("Your session ended. Sign in again to see your classes.", color = fg, fontSize = 16.sp)
            GoogleSection(fg) { message = it }
            // the other ways stay folded away: Google is the way to sign in
            var others by rememberSaveable { mutableStateOf(false) }
            Spacer(Modifier.height(20.dp))
            TextButton(onClick = { others = !others }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text(if (others) "Hide other ways" else "Other ways to sign in", color = fg.copy(alpha = 0.6f), fontSize = 13.sp)
            }
            if (others) {
            Text("If the Google button doesn't work on this phone:", color = fg.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
            Text("With a computer and a USB cable", color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            for (step in listOf(
                "1. Plug this phone into the computer (with USB debugging on).",
                "2. On the computer, run tools/sign-in.sh from the MHS Today apps.",
                "3. Sign in with Google in the window that opens. It closes by itself, and this phone is signed in.",
            )) Text(step, color = fg.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.padding(vertical = 2.dp))
            Spacer(Modifier.height(12.dp))
            Text("Or copy and paste", color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            for (step in listOf(
                "1. On a computer, open a private window and sign in at mhstoday.com.",
                "2. Press F12 → Storage (Firefox) or Application (Chrome) → Cookies → https://mhstoday.com.",
                "3. Copy the value of __Host-mhs_sid and get it to this phone (a note to yourself, say).",
                "4. Close the window without signing out. Copy the value on this phone, then tap Paste and sign in.",
            )) Text(step, color = fg.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.padding(vertical = 2.dp))
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = session, onValueChange = { session = it.trim() },
                label = { Text("Session") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy && session.isNotBlank(), onClick = { link(session) }) { Text("Sign in") }
                OutlinedButton(enabled = !busy, onClick = {
                    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (text.isNullOrBlank()) message = "Nothing to paste: copy the session first." else link(text)
                }) { Text("Paste and sign in", color = fg) }
            }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 20.dp))
        OutlinedButton(enabled = !busy && !snap.syncing, onClick = {
            scope.launch { message = if (repo.sync()) "Up to date" else "Can't reach mhstoday.com: using the saved copy" }
        }) { Text(if (snap.syncing) "Updating…" else "Update now", color = fg) }
        if (snap.lastSync > 0) Text("Saved ${ago(snap.lastSync)}", color = fg.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        if (snap.signedIn) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(enabled = !busy, onClick = {
                busy = true; scope.launch { repo.signOut(); message = "Signed out"; busy = false }
            }) { Text("Sign out", color = fg) }
            Text("Signing out here signs your watch out too, and ends the session on mhstoday.com.", color = fg.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** "Sign in with Google" (see GoogleSignIn), and the one-time setting it needs on Android 12 and newer. */
@Composable
private fun GoogleSection(fg: androidx.compose.ui.graphics.Color, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(GoogleSignIn.linksAllowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = GoogleSignIn.linksAllowed(context) }
    var busy by remember { mutableStateOf(false) }
    // only when the site can't hand Google's answer straight back to the app (found out on the first try)
    var needsSetting by rememberSaveable { mutableStateOf(false) }
    Text("See your own classes, rooms and lunch here, on your widgets and on your watch.",
        color = fg.copy(alpha = 0.85f), fontSize = 16.sp, modifier = Modifier.padding(bottom = 18.dp))
    if (needsSetting && !allowed) {
        Text("First, one setting (once)", color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Google sends you back to mhstoday.com after signing in. Let MHS Today open that link: tap Open the setting, " +
                "then Add link, tick mhstoday.com, tap Add, and come back here.",
            color = fg.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.padding(vertical = 4.dp),
        )
        OutlinedButton(onClick = { GoogleSignIn.openLinkSettings(context) }) { Text("Open the setting", color = fg) }
        Spacer(Modifier.height(8.dp))
    }
    Button(enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), onClick = {
        busy = true
        scope.launch {
            try { GoogleSignIn.start(context) }
            catch (_: GoogleSignIn.NeedsLinkSetting) { needsSetting = true }
            catch (e: Exception) { onMessage(e.message ?: "Google sign-in didn't start. Try again.") }
            busy = false
        }
    }) { Text(if (busy) "Opening Google…" else "Sign in with Google", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
    Text("Use your school Google account. Google's own page opens, and you come back here signed in.",
        color = fg.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
}
