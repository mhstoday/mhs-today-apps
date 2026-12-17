package app.mhstoday.watch

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
import app.mhstoday.watch.data.DayTimeline
import app.mhstoday.watch.data.Repo
import app.mhstoday.watch.logic.SimpleMode
import app.mhstoday.watch.logic.SimpleState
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
        val snap = Repo.get(this).state.value
        val day = DayTimeline.today(snap)
            ?: return ComplicationDataTimeline(data(request.complicationType, null, null, null) ?: return null, emptyList())
        val first = day.entries.first()
        val default = data(request.complicationType, first.state, first.untilMs, day.mode) ?: return null
        val entries = day.entries.drop(1).mapNotNull { e ->
            val d = data(request.complicationType, e.state, e.untilMs, day.mode) ?: return@mapNotNull null
            TimelineEntry(TimeInterval(Instant.ofEpochMilli(e.startMs!!), Instant.ofEpochMilli(e.endMs ?: day.midnightMs)), d)
        }
        return ComplicationDataTimeline(default, entries)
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
    private fun data(type: ComplicationType, st: SimpleState?, untilMs: Long?, mode: SimpleMode?): ComplicationData? {
        val tap = openApp()
        if (st == null) { // no calendar saved yet
            return when (type) {
                ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(plain("MHS"), plain("MHS Today: open the app"))
                    .setTapAction(tap).build()
                ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(plain("MHS Today"), plain("MHS Today: open the app"))
                    .setTitle(plain("Open the app")).setTapAction(tap).build()
                else -> null
            }
        }
        val description = plain(st.title + (st.left?.let { ", ${SimpleMode.minutesText(it)} ${st.leftLabel}" } ?: ""))
        val countdown = untilMs?.let { countdownText(it, null) }
        val shortText: ComplicationText = countdown ?: plain(if (st.day.schoolDay) "Done" else "Off")
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(shortText, description)
                .setTitle(plain(st.short)).setTapAction(tap).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(plain(st.title), description)
                .setTitle(untilMs?.let { countdownText(it, "^1 ${st.leftLabel}") } ?: st.next?.let { plain(it) } ?: plain(st.day.date.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }))
                .setTapAction(tap).build()
            ComplicationType.RANGED_VALUE -> {
                if (untilMs == null || st.left == null) {
                    // nothing counting down: a full ring with the day's state
                    RangedValueComplicationData.Builder(0f, 0f, 1f, description).setText(shortText).setTitle(plain(st.short)).setTapAction(tap).build()
                } else {
                    val total = (st.left * 60).toFloat()
                    // seconds left, counted by the watch face from the platform clock
                    val left = DynamicInstant.platformTimeWithSecondsPrecision()
                        .durationUntil(DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(untilMs)))
                        .toIntSeconds().asFloat()
                    RangedValueComplicationData.Builder(left, total, 0f, total, description)
                        .setText(shortText).setTitle(plain(st.short)).setTapAction(tap).build()
                }
            }
            else -> null
        }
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
        /** Rebuild the complication on every watch face that shows it (new data, signed in or out). */
        fun refresh(context: Context) {
            try {
                ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, SimpleComplicationService::class.java)).requestUpdateAll()
            } catch (_: Exception) { }
        }
    }
}

