package app.mhstoday.common

import android.content.Context
import android.content.SharedPreferences
import app.mhstoday.shared.Api
import app.mhstoday.shared.Bell
import app.mhstoday.shared.DayTimeline
import app.mhstoday.shared.SchoolCalendar
import app.mhstoday.shared.SchoolClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** What Simple mode needs, as last saved on the device. */
data class Snapshot(
    val calendar: SchoolCalendar? = null,
    val offsetMs: Long = 0,
    val classes: Map<String, SchoolClass> = emptyMap(),
    val signedIn: Boolean = false,
    val userName: String? = null,
    val signInEnded: Boolean = false, // the session ran out or was signed out elsewhere: sign in again
    val lastSync: Long = 0,
    val offline: Boolean = false, // the last try to reach mhstoday.com failed
    val syncing: Boolean = false,
    val options: Options = Options(),
    val widgetFollowsApp: Boolean = true,
    val ownWidgetOptions: Options = Options(),
) {
    /** What the widget shows (the watch's tile, the phone's home-screen widget): the app's options, or its own. */
    val widgetOptions: Options get() = if (widgetFollowsApp) options else ownWidgetOptions

    /** The bells from now on, for tiles, complications and widgets; null until a calendar is saved. */
    fun timeline(o: Options = options, nowMs: Long = System.currentTimeMillis()): DayTimeline.Day? =
        calendar?.let { DayTimeline.build(it, classes, offsetMs, o.h24, nowMs) }
}

/** Simple mode's options (the ones from the site that fit a watch or phone; keepAwake is the phone's). */
data class Options(
    val next: Boolean = true,
    val schedule: Boolean = true,
    val date: Boolean = true,
    val seconds: Boolean = false,
    val h24: Boolean = false,
    val minutes: Boolean = false,
    val theme: String = "black", // black | dark (the site's dark blue) | light (phone)
    val accent: String = "gold", // gold | blue | green | pink | plain
    val keepAwake: Boolean = false, // keep the screen on while Simple mode is showing (phone; the site does this too)
    val liveTimer: Boolean = false, // the class timer: an ongoing notification / Live Update / watch Ongoing Activity (ClassTimer); OFF by default
)

/**
 * Keeps the school calendar and your classes on the device, so Simple mode works with no connection:
 * the calendar holds every school day of the year, and the day letter and bell schedule are worked
 * out on the device. A sync (app opened, every few hours in the background) refreshes the copy.
 */
class Repo private constructor(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("mhs", Context.MODE_PRIVATE)
    private val calendarFile = File(context.filesDir, "calendar.json")
    private val classesFile = File(context.filesDir, "classes.json")
    private val lock = Mutex()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Snapshot> = _state

    private val token: String? get() = prefs.getString(KEY_TOKEN, null)

    private fun load(): Snapshot {
        val (cal, offset) = readCalendar()
        val signedIn = token != null
        return Snapshot(
            calendar = cal,
            offsetMs = offset,
            classes = if (signedIn) readClasses() else emptyMap(),
            signedIn = signedIn,
            userName = prefs.getString(KEY_NAME, null),
            signInEnded = prefs.getBoolean(KEY_ENDED, false),
            lastSync = prefs.getLong(KEY_SYNCED, 0),
            offline = prefs.getBoolean(KEY_OFFLINE, false),
            options = readOptions("opt."),
            widgetFollowsApp = prefs.getBoolean(KEY_WIDGET_FOLLOWS, true),
            ownWidgetOptions = readOptions("tile."),
        )
    }

    private fun readCalendar(): Pair<SchoolCalendar?, Long> = try {
        val d = JSONObject(calendarFile.readText())
        SchoolCalendar.fromJson(d.optString("tz", "America/Chicago"), d.getJSONObject("calendar")) to
            prefs.getLong(KEY_OFFSET, 0).let { if (Math.abs(it) >= MIN_CLOCK_FIX_MS) it else 0L }
    } catch (_: Exception) { null to 0L }

    private fun readClasses(): Map<String, SchoolClass> = try {
        Bell.classesFromJson(JSONObject(classesFile.readText()))
    } catch (_: Exception) { emptyMap() }

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /** Fetches the calendar (and your classes when signed in). Keeps the saved copy when offline. */
    suspend fun sync(catchUp: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        // signed in or out on the other device (phone or watch) meanwhile: the same here first
        if (catchUp) SessionSync.catchUp(context, this@Repo)
        lock.withLock {
            _state.value = _state.value.copy(syncing = true)
            val ok = try {
                val started = System.currentTimeMillis()
                val cal = Api.calendar()
                val took = System.currentTimeMillis() - started
                writeAtomic(calendarFile, cal.toString())
                // The device's own clock is set from the network and is right, so it's used as is.
                // The server's clock only counts when the request was quick (a request the device slept
                // through can take minutes, which once put the clock minutes off) and the device's clock is
                // clearly wrong. The tile and watch face use the watch's clock too, so everything agrees.
                if (took < MAX_ROUND_TRIP_MS) {
                    val measured = cal.optLong("serverTime", started) - (started + took / 2)
                    prefs.edit().putLong(KEY_OFFSET, if (Math.abs(measured) >= MIN_CLOCK_FIX_MS) measured else 0L).apply()
                }
                token?.let { syncAccount(it) }
                prefs.edit().putLong(KEY_SYNCED, System.currentTimeMillis()).putBoolean(KEY_OFFLINE, false).apply()
                true
            } catch (_: IOException) {
                prefs.edit().putBoolean(KEY_OFFLINE, true).apply()
                false
            } catch (_: Exception) {
                prefs.edit().putBoolean(KEY_OFFLINE, true).apply()
                false
            }
            _state.value = load().copy(syncing = false)
            changed()
            ok
        }
    }

    private fun syncAccount(t: String) {
        val user = Api.me(t).optJSONObject("user")
        if (user == null) { // the session is over (60 days, or signed out everywhere): back to the school's schedule
            forget(ended = true)
            return
        }
        prefs.edit().putString(KEY_NAME, displayName(user)).putBoolean(KEY_ENDED, false).apply()
        // as simple.js does: no classes until the Privacy & Terms are agreed to on the site
        if (!user.optBoolean("mustAgree", false)) writeAtomic(classesFile, Api.classes(t).toString())
    }

    private fun displayName(user: JSONObject) =
        user.optString("displayName").ifEmpty { user.optString("name") }.ifEmpty { "your account" }

    sealed class LinkResult {
        data class Linked(val name: String) : LinkResult()
        data class Failed(val message: String) : LinkResult()
    }

    /**
     * Signs in with a session from the site (checked with /api/me first). [share]: sign the other device
     * (phone or watch) in too; false when the session came from it.
     */
    suspend fun link(input: String?, share: Boolean = true): LinkResult = withContext(Dispatchers.IO) {
        val t = Api.cleanToken(input) ?: return@withContext LinkResult.Failed("That doesn't look like an MHS Today session.")
        val user = try { Api.me(t).optJSONObject("user") } catch (e: IOException) {
            return@withContext LinkResult.Failed("Can't reach mhstoday.com: ${e.message}")
        } ?: return@withContext LinkResult.Failed("mhstoday.com doesn't know that session. Sign in again and copy it once more.")
        lock.withLock {
            prefs.edit().putString(KEY_TOKEN, t).putString(KEY_NAME, displayName(user)).putBoolean(KEY_ENDED, false).apply()
            classesFile.delete()
        }
        if (share) SessionSync.publish(context, t)
        sync(catchUp = false)
        LinkResult.Linked(displayName(user))
    }

    /** Signs out: ends the session on the site too (when it can be reached), forgets your classes, and signs the other device out. */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        signedOutElsewhere()
        SessionSync.publish(context, null)
    }

    /** Signed out (here, or on the other device): ends this session on the site too and forgets your classes. */
    suspend fun signedOutElsewhere() = withContext(Dispatchers.IO) {
        token?.let { t -> try { Api.logout(t) } catch (_: Exception) { /* offline: the session runs out by itself */ } }
        lock.withLock { forget(ended = false) }
        _state.value = load()
        changed()
    }

    /** The session itself, for showing the site signed in as you (the phone app's web view). */
    val session: String? get() = token

    /** Your classes as the site just saved them (My classes, in the phone app): Simple mode and the widget follow at once. */
    suspend fun classesSaved(classes: JSONObject) = withContext(Dispatchers.IO) {
        lock.withLock { if (token != null) writeAtomic(classesFile, classes.toString()) }
        _state.value = load().copy(syncing = _state.value.syncing)
        changed()
    }

    /** The site answered "sign in" (401) to a page: the session is over. */
    suspend fun sessionEnded() = withContext(Dispatchers.IO) {
        lock.withLock { if (token != null) forget(ended = true) }
        _state.value = load()
        changed()
    }

    private fun forget(ended: Boolean) {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_NAME).putBoolean(KEY_ENDED, ended).apply()
        classesFile.delete()
    }

    private fun readOptions(prefix: String): Options {
        val d = Options()
        return Options(
            next = prefs.getBoolean("${prefix}next", d.next),
            schedule = prefs.getBoolean("${prefix}schedule", d.schedule),
            date = prefs.getBoolean("${prefix}date", d.date),
            seconds = prefs.getBoolean("${prefix}seconds", d.seconds),
            h24 = prefs.getBoolean("${prefix}h24", d.h24),
            minutes = prefs.getBoolean("${prefix}minutes", d.minutes),
            theme = prefs.getString("${prefix}theme", d.theme) ?: d.theme,
            accent = prefs.getString("${prefix}accent", d.accent) ?: d.accent,
            keepAwake = prefs.getBoolean("${prefix}keepAwake", d.keepAwake),
            liveTimer = prefs.getBoolean("${prefix}liveTimer", d.liveTimer),
        )
    }

    private fun writeOptions(prefix: String, o: Options) {
        prefs.edit()
            .putBoolean("${prefix}next", o.next).putBoolean("${prefix}schedule", o.schedule).putBoolean("${prefix}date", o.date)
            .putBoolean("${prefix}seconds", o.seconds).putBoolean("${prefix}h24", o.h24).putBoolean("${prefix}minutes", o.minutes)
            .putString("${prefix}theme", o.theme).putString("${prefix}accent", o.accent)
            .putBoolean("${prefix}keepAwake", o.keepAwake).putBoolean("${prefix}liveTimer", o.liveTimer)
            .apply()
    }

    fun setOptions(o: Options) {
        writeOptions("opt.", o)
        _state.value = _state.value.copy(options = o)
        changed()
    }

    /** The widget's own options; it uses them once "Same as the app" is off. */
    fun setWidgetOptions(o: Options) {
        writeOptions("tile.", o)
        _state.value = _state.value.copy(ownWidgetOptions = o)
        changed()
    }

    /** Turning "Same as the app" off starts the widget's own options from the app's, so nothing jumps. */
    fun setWidgetFollowsApp(follow: Boolean) {
        val cur = _state.value
        val edit = prefs.edit().putBoolean(KEY_WIDGET_FOLLOWS, follow)
        if (!follow && !prefs.contains("tile.next")) { edit.apply(); setWidgetOptions(cur.options) } else edit.apply()
        _state.value = _state.value.copy(widgetFollowsApp = follow)
        changed()
    }

    private fun changed() { onChanged?.invoke(context) }

    companion object {
        /** Set by each app: redraw its tile, complication or widgets (new data, options, signed in or out). */
        @Volatile var onChanged: ((Context) -> Unit)? = null

        private const val KEY_TOKEN = "token"
        private const val KEY_NAME = "name"
        private const val KEY_ENDED = "ended"
        private const val KEY_OFFSET = "clockOffset" // (was "offset": dropped, it could be minutes off)
        private const val KEY_SYNCED = "synced"
        private const val KEY_OFFLINE = "offline"
        private const val KEY_WIDGET_FOLLOWS = "tile.followsApp" // (named before the phone app; the key stays so settings carry over)
        private const val MAX_ROUND_TRIP_MS = 3_000L
        private const val MIN_CLOCK_FIX_MS = 2 * 60_000L

        @Volatile private var instance: Repo? = null
        fun get(context: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(context.applicationContext).also { instance = it }
        }
    }
}
