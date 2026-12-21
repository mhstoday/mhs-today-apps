package app.mhstoday.watch

import android.os.Build
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import app.mhstoday.shared.DayTimeline
import app.mhstoday.common.Repo
import app.mhstoday.shared.SimpleMode
import app.mhstoday.shared.SimpleState
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Simple mode on the watch face (a complication): the block you're in and a live countdown, which the
 * watch face counts down by itself. One timeline entry per bell, worked out ahead from the saved
 * calendar, so it keeps going offline. Tap it to open the app.
 *   Short text:   "12m" over "Chemistry"
 *   Long text:    "Hour 3 – Chemistry" · "12 min left"
 *   Ranged value: a ring that empties as the block runs out, with the minutes left
 */
class SimpleComplicationService : SuspendingTimelineComplicationDataSourceService() {

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        val type = request.complicationType
        return try {
            val repo = Repo.get(this)
            // nothing saved yet: get the (public) calendar here instead of asking for the app to be opened
            if (repo.state.value.timeline() == null) try { kotlinx.coroutines.withTimeoutOrNull(8_000) { repo.sync() } } catch (_: Exception) {}
            val snap = repo.state.value
            val day = snap.timeline()
                ?: return ComplicationDataTimeline(data(type, null, null) ?: return null, emptyList())
            val first = day.entries.first()
            val default = data(type, first.state, first.untilMs) ?: return null
            // the bells of the next few days, so the watch face moves on even if it isn't asked again
            val entries = day.entries.drop(1).mapNotNull { e ->
                val start = e.startMs ?: return@mapNotNull null
                val end = e.endMs ?: (start + 24 * 3600_000L) // the last one: a day, then the default
                if (end <= start) return@mapNotNull null
                val d = data(type, e.state, e.untilMs) ?: return@mapNotNull null
                TimelineEntry(TimeInterval(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end)), d)
            }
            ComplicationDataTimeline(default, entries)
        } catch (e: Exception) {
            // never a blank slot on the watch face
            Log.w(TAG, "Couldn't build the complication", e)
            data(type, null, null)?.let { ComplicationDataTimeline(it, emptyList()) }
        }
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = when (type) {
        ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(plain("12m"), plain("Hour 3, 12 minutes left"))
            .setTitle(plain("Hr 3")).build()
        ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(plain("Hour 3 – Chemistry"), plain("Hour 3, 12 minutes left"))
            .setTitle(plain("12 min left")).build()
        ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(12f, 0f, 62f, plain("Hour 3, 12 minutes left"))
            .setText(plain("12m")).setTitle(plain("Hr 3")).build()
        else -> null
    }

    /** The complication for one stretch of the day; [untilMs] is when its countdown ends (null: no countdown). */
    private fun data(type: ComplicationType, st: SimpleState?, untilMs: Long?): ComplicationData? {
        val tap = openApp()
        if (st == null) { // no calendar saved yet
            return when (type) {
                ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(plain("MHS"), plain("MHS Today: getting the calendar"))
                    .setTapAction(tap).build()
                ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(plain("MHS Today"), plain("MHS Today: getting the calendar"))
                    .setTitle(plain("Getting the calendar…")).setTapAction(tap).build()
                else -> null
            }
        }
        val tiny = tinyName(st)
        val description = plain(st.title + (st.left?.let { ", ${SimpleMode.minutesText(it)} ${st.leftLabel}" } ?: ""))
        val countdown = untilMs?.let { countdownText(it, null) }
        val shortText: ComplicationText = countdown ?: plain(if (st.day.schoolDay) "Done" else "Off")
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(shortText, description)
                .setTitle(plain(tiny)).setTapAction(tap).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(plain(st.title), description)
                .setTitle(untilMs?.let { countdownText(it, "^1 ${st.leftLabel}") } ?: st.next?.let { plain(it) } ?: plain(st.day.date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }))
                .setTapAction(tap).build()
            ComplicationType.RANGED_VALUE -> {
                val minutesLeft = st.left
                if (untilMs == null || minutesLeft == null) {
                    // nothing counting down: a full ring with the day's state
                    RangedValueComplicationData.Builder(0f, 0f, 1f, description).setText(shortText).setTitle(plain(tiny)).setTapAction(tap).build()
                } else {
                    val total = (minutesLeft * 60).toFloat()
                    if (Build.VERSION.SDK_INT >= 33) {
                        // seconds left, counted by the watch face from the platform clock
                        val left = DynamicInstant.platformTimeWithSecondsPrecision()
                            .durationUntil(DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(untilMs)))
                            .toIntSeconds().asFloat()
                        RangedValueComplicationData.Builder(left, total, 0f, total, description)
                            .setText(shortText).setTitle(plain(tiny)).setTapAction(tap).build()
                    } else {
                        // Wear OS 3 (before Android 13) has no self-counting values: the ring is as full as it
                        // was at the last update, and the text still counts down by itself
                        val left = ((untilMs - System.currentTimeMillis()) / 1000f).coerceIn(0f, total)
                        RangedValueComplicationData.Builder(left, 0f, total, description)
                            .setText(shortText).setTitle(plain(tiny)).setTapAction(tap).build()
                    }
                }
            }
            else -> null
        }
    }

    /** A name that fits a small slot: the class if it's short, else its hour ("Hr 3"), else cut short. */
    private fun tinyName(st: SimpleState): String {
        if (st.short.length <= 8) return st.short
        st.current?.label?.let { label -> Regex("^Hour (\\d)").find(label)?.let { return "Hr ${it.groupValues[1]}" } }
        return st.short.take(7) + "…"
    }

    /** "12m", "1h 5m": counted down live by the watch face. [around] puts it in a sentence ("^1 left"). */
    private fun countdownText(untilMs: Long, around: String?): ComplicationText =
        TimeDifferenceComplicationText.Builder(TimeDifferenceStyle.SHORT_DUAL_UNIT, CountDownTimeReference(Instant.ofEpochMilli(untilMs)))
            .setMinimumTimeUnit(TimeUnit.MINUTES)
            .apply { if (around != null) setText(around) }
            .build()

    private fun plain(s: String) = PlainComplicationText.Builder(s).build()

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val TAG = "MhsComplication"

        /** Rebuild the complication on every watch face that shows it (new data, signed in or out). */
        fun refresh(context: Context) {
            try {
                ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, SimpleComplicationService::class.java)).requestUpdateAll()
            } catch (_: Exception) { }
        }
    }
}

