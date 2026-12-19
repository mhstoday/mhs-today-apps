package app.mhstoday.phone.ui.site

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.mhstoday.phone.data.Avatar
import app.mhstoday.phone.data.Fetch
import app.mhstoday.phone.data.SiteData
import app.mhstoday.phone.ui.ago
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ---- the site's colors (public/css/style.css), light or dark with the phone ----------------------------

data class SiteColors(
    val dark: Boolean,
    val primary: Color, val onPrimary: Color, val link: Color, val gold: Color, val onGold: Color,
    val bg: Color, val card: Color, val text: Color, val muted: Color, val border: Color,
    val current: Color, val danger: Color, val ok: Color, val warnBg: Color, val warnText: Color, val nav: Color,
)

private val LIGHT = SiteColors(
    false, Color(0xFF183890), Color.White, Color(0xFF183890), Color(0xFFF8DD23), Color(0xFF1C1A00),
    Color(0xFFF4F6FB), Color.White, Color(0xFF1A1D23), Color(0xFF566070), Color(0xFFDFE3EA),
    Color(0xFFFFF4C2), Color(0xFFB42318), Color(0xFF157347), Color(0xFFFFF4D6), Color(0xFF6B4A00), Color(0xFF183890),
)
private val DARK = SiteColors(
    true, Color(0xFF8AA4FF), Color(0xFF0B1224), Color(0xFF9BB0FF), Color(0xFFF8DD23), Color(0xFF1C1A00),
    Color(0xFF0E1320), Color(0xFF171D2C), Color(0xFFE8EBF2), Color(0xFFA0AABB), Color(0xFF2B3448),
    Color(0xFF3B3412), Color(0xFFFF8A80), Color(0xFF6FD3A0), Color(0xFF3B3412), Color(0xFFFFD97A), Color(0xFF12296B),
)

val LocalSite = staticCompositionLocalOf { LIGHT }
val site: SiteColors @Composable get() = LocalSite.current

@Composable
fun SiteTheme(content: @Composable () -> Unit) {
    val c = if (isSystemInDarkTheme()) DARK else LIGHT
    val scheme = if (c.dark) darkColorScheme(
        primary = c.primary, onPrimary = c.onPrimary, background = c.bg, onBackground = c.text, surface = c.card, onSurface = c.text,
        surfaceVariant = c.card, onSurfaceVariant = c.muted, outline = c.muted, outlineVariant = c.border, secondaryContainer = c.border, surfaceContainer = c.card,
        surfaceContainerHigh = c.card, surfaceContainerHighest = c.border, error = c.danger,
    ) else lightColorScheme(
        primary = c.primary, onPrimary = c.onPrimary, background = c.bg, onBackground = c.text, surface = c.card, onSurface = c.text,
        surfaceVariant = c.card, onSurfaceVariant = c.muted, outline = c.muted, outlineVariant = c.border, secondaryContainer = Color(0xFFDBE4FF), surfaceContainer = c.card,
        surfaceContainerHigh = c.card, surfaceContainerHighest = c.border, error = c.danger,
    )
    CompositionLocalProvider(LocalSite provides c) { MaterialTheme(colorScheme = scheme, content = content) }
}

// ---- loading a page's data: the saved copy when offline, again when the app comes back ----------------

@Stable
class Loader<T>(private val scope: CoroutineScope, private val data: SiteData, private val fetch: suspend Fetch.() -> T) {
    var value by mutableStateOf<T?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var loading by mutableStateOf(false); private set
    var savedAt by mutableStateOf<Long?>(null); private set
    var needsSignIn by mutableStateOf(false); private set

    fun reload() {
        if (loading) return
        loading = true
        scope.launch {
            val f = Fetch(data)
            try {
                value = f.fetch()
                savedAt = f.savedAt
                error = null
                needsSignIn = false
            } catch (e: SiteData.NotSignedIn) {
                needsSignIn = true
                error = e.message
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong"
            }
            loading = false
        }
    }
}

@Composable
fun <T> rememberLoader(vararg keys: Any?, fetch: suspend Fetch.() -> T): Loader<T> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loader = remember(*keys) { Loader(scope, SiteData.get(context), fetch) }
    LaunchedEffect(loader) { loader.reload() }
    var resumed by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (resumed) loader.reload() else resumed = true }
    return loader
}

/** Runs a change (save, delete, check off), saying what went wrong if it fails; [then] on success. */
class Actions(private val scope: CoroutineScope, private val context: android.content.Context) {
    var busy by mutableStateOf(false); private set
    val data: SiteData get() = SiteData.get(context)

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun run(done: String? = null, then: () -> Unit = {}, block: suspend SiteData.() -> Unit) {
        busy = true
        scope.launch {
            try {
                data.block()
                // (the preview sends nothing: say so, rather than "Saved" with nothing changing)
                if (app.mhstoday.phone.data.Demo.on) toast("Preview: nothing is saved") else done?.let { toast(it) }
                then()
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Something went wrong", Toast.LENGTH_LONG).show()
            }
            busy = false
        }
    }
}

@Composable
fun rememberActions(): Actions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember { Actions(scope, context) }
}

// ---- page layout ---------------------------------------------------------------------------------------

/**
 * A page: pull down to refresh, the offline / error line at the top, then the cards. [loader] null: a
 * page with nothing to load.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(loader: Loader<*>?, onSignIn: () -> Unit = {}, content: LazyListScope.() -> Unit) {
    val c = site
    PullToRefreshBox(
        isRefreshing = loader?.loading == true && loader.value != null,
        onRefresh = { loader?.reload() },
        modifier = Modifier.fillMaxSize().background(c.bg),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (loader != null) {
                val saved = loader.savedAt
                if (loader.needsSignIn) item { SignInCard(onSignIn) }
                else if (loader.error != null && loader.value == null) item {
                    Notice(loader.error ?: "", error = true) { TextButton(onClick = { loader.reload() }) { Text("Try again") } }
                } else if (saved != null) item { Notice("Offline · showing the copy saved ${ago(saved)}") }
                if (loader.value == null && loader.error == null) item { Muted("Loading…", Modifier.padding(24.dp)) }
            }
            if (loader == null || loader.value != null) content()
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun SignInCard(onSignIn: () -> Unit) = SiteCard {
    Text("Sign in to see this", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = site.text)
    Muted("Your classes, assignments, events and friends are on your MHS Today account.")
    Spacer(Modifier.height(8.dp))
    Button(onClick = onSignIn) { Text("Sign in") }
}

private val PAGE_WIDTH = 720.dp

@Composable
fun SiteCard(modifier: Modifier = Modifier, title: String? = null, aside: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = site
    Column(
        modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth()
            .background(c.card, RoundedCornerShape(12.dp))
            .border(1.dp, c.border, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (title != null || aside != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (title != null) Text(title, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = c.text, modifier = Modifier.weight(1f))
            aside?.invoke()
        }
        content()
    }
}

@Composable
fun PageTitle(text: String, sub: String? = null) {
    Column(Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth()) {
        if (text.isNotEmpty()) Text(text, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = site.text)
        if (sub != null) Muted(sub)
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, size: TextUnit = 14.sp, center: Boolean = false) =
    Text(text, modifier = modifier, color = site.muted, fontSize = size, textAlign = if (center) TextAlign.Center else null)

@Composable
fun Small(text: String, modifier: Modifier = Modifier, color: Color = site.text) = Text(text, modifier = modifier, color = color, fontSize = 14.sp)

@Composable
fun Strong(text: String, modifier: Modifier = Modifier, color: Color = site.text, size: TextUnit = 16.sp) =
    Text(text, modifier = modifier, color = color, fontSize = size, fontWeight = FontWeight.Bold)

@Composable
fun Notice(text: String, error: Boolean = false, good: Boolean = false, actions: (@Composable RowScope.() -> Unit)? = null) {
    val c = site
    val bg = when { error -> if (c.dark) Color(0xFF4D1D1A) else Color(0xFFFDE2E1); good -> if (c.dark) Color(0xFF173D27) else Color(0xFFDCF3E4); else -> c.warnBg }
    val fg = when { error -> if (c.dark) Color(0xFFFFC1BB) else Color(0xFF8A1C14); good -> if (c.dark) Color(0xFFA6E7BF) else Color(0xFF13562F); else -> c.warnText }
    Row(
        Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth().background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = fg, fontSize = 14.sp, modifier = Modifier.weight(1f))
        actions?.invoke(this)
    }
}

@Composable
fun Badge(text: String, bg: Color = site.gold, fg: Color = site.onGold) =
    Text(
        text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 1.dp),
    )

/** The badge colors of style.css: kinds of classwork, kinds of events. */
@Composable
fun KindBadge(kind: String, text: String) {
    val d = site.dark
    val (bg, fg) = when (kind) {
        "test", "holidays" -> if (d) Color(0xFF4D1D1A) to Color(0xFFFFC1BB) else Color(0xFFFDE2E1) to Color(0xFF8A1C14)
        "quiz", "clubs" -> if (d) Color(0xFF4A3F0E) to Color(0xFFFDE58A) else Color(0xFFFDF3C4) to Color(0xFF5C4A00)
        "assignment", "sports" -> if (d) Color(0xFF22345F) to Color(0xFFC9D6FF) else Color(0xFFDBE4FF) to Color(0xFF183890)
        "project", "community" -> if (d) Color(0xFF173D27) to Color(0xFFA6E7BF) else Color(0xFFDCF3E4) to Color(0xFF13562F)
        else -> site.border to site.text
    }
    Badge(text, bg, fg)
}

@Composable
fun Dot(color: Long?, size: Dp = 10.dp) {
    val c = site
    Box(Modifier.size(size).background(color?.let { Color(it) } ?: c.border, CircleShape))
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(site.border))

@Composable
fun SmallButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), modifier = Modifier.height(34.dp)) {
        Text(text, fontSize = 14.sp)
    }

@Composable
fun SecondaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp), modifier = Modifier.height(34.dp)) {
        Text(text, fontSize = 14.sp, color = site.text)
    }

@Composable
fun LinkButton(text: String, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) =
    TextButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.height(30.dp)) {
        Text(text, fontSize = 14.sp, color = if (danger) site.danger else site.link)
    }

@Composable
fun ButtonRow(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

/** Previous / Next school day, and Back to today. */
@Composable
fun DayNav(prev: (() -> Unit)?, next: (() -> Unit)?, back: (() -> Unit)?, extra: (@Composable () -> Unit)? = null) = ButtonRow {
    if (prev != null) SecondaryButton("← Previous", onClick = prev)
    if (next != null) SecondaryButton("Next →", onClick = next)
    if (back != null) SmallButton("Back to today", onClick = back)
    extra?.invoke()
}

// ---- avatars (js/avatars.js): an emoji, or initials, on a color --------------------------------------

val AVATAR_COLORS = linkedMapOf(
    "blue" to 0xFF183890, "gold" to 0xFFD99B00, "red" to 0xFFC62828, "green" to 0xFF15803D,
    "purple" to 0xFF7C3AED, "pink" to 0xFFC2189B, "teal" to 0xFF0F766E, "gray" to 0xFF4B5563,
)
val AVATAR_EMOJIS = listOf(
    "🐎", "🦅", "🐺", "🦊", "🐻", "🐱", "🐶", "🐼", "🐸", "🦁", "🐯", "🐙", "🦋", "🐢", "🐧", "🦈",
    "⚽", "🏀", "🏈", "⚾", "🎾", "🏐", "🏒", "🏊", "🎸", "🎹", "🥁", "🎨", "🎭", "📚", "🔬", "💻",
    "🎮", "🎧", "📷", "🌟", "🔥", "🌈", "🍕", "☕",
)

fun initials(name: String?): String {
    val parts = (name ?: "").replace(Regex("[^\\p{L}\\p{N} ]"), "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val first = parts.getOrNull(0)?.let { String(Character.toChars(it.codePointAt(0))) } ?: "?"
    val second = parts.getOrNull(1)?.let { String(Character.toChars(it.codePointAt(0))) } ?: ""
    return (first + second).uppercase()
}

@Composable
fun AvatarView(name: String?, avatar: Avatar, size: Dp = 32.dp) {
    val emoji = avatar.emoji.takeIf { it in AVATAR_EMOJIS }
    Box(
        Modifier.size(size).background(Color(AVATAR_COLORS[avatar.color] ?: AVATAR_COLORS.getValue("blue")), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji ?: initials(name), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * if (emoji != null) 0.5f else 0.38f).sp)
    }
}

@Composable
fun Gap(h: Dp = 4.dp) = Spacer(Modifier.height(h))

@Composable
fun HGap(w: Dp = 6.dp) = Spacer(Modifier.width(w))
