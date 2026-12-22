package app.mhstoday.phone.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import app.mhstoday.common.Options
import app.mhstoday.common.Repo
import app.mhstoday.common.Snapshot
import app.mhstoday.phone.MainActivity
import app.mhstoday.phone.R
import app.mhstoday.phone.ui.accentColor
import app.mhstoday.phone.ui.foreground
import app.mhstoday.shared.Bell
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Simple mode on the home screen. A widget can't tick, so: the clock is a TextClock and the countdown a
 * Chronometer (both tick by themselves), and an alarm at the next bell redraws the rest from the saved
 * timeline. It never needs the internet; the app and its background sync keep the saved copy fresh.
 */
class SimpleWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = updateAll(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) =
        updateAll(context)

    override fun onDisabled(context: Context) = updateAll(context) // drops the alarm when no widget of any kind is left

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> updateAll(context)
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        private const val TAG = "SimpleWidget"
        private const val ACTION_TICK = "app.mhstoday.phone.WIDGET_TICK"

        /** Redraws every MHS Today widget (all three kinds), and sets the alarm for the next bell. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val snap = Repo.get(context).state.value
            var nextMs: Long? = null
            var any = false
            val kinds = listOf<Pair<Class<*>, (Context, Snapshot, Bundle) -> Pair<RemoteViews, Long?>>>(
                SimpleWidget::class.java to ::build,
                ScheduleWidget::class.java to MoreWidgets::schedule,
                WeekWidget::class.java to MoreWidgets::week,
            )
            for ((kind, draw) in kinds) {
                for (id in manager.getAppWidgetIds(ComponentName(context, kind))) {
                    any = true
                    val views = try {
                        val (v, next) = draw(context, snap, manager.getAppWidgetOptions(id))
                        if (next != null) nextMs = minOf(nextMs ?: next, next)
                        v
                    } catch (e: Exception) {
                        // never leave a blank widget: say so, and try again at the next alarm
                        Log.e(TAG, "couldn't draw the widget", e)
                        nextMs = System.currentTimeMillis() + 15 * 60_000
                        message(context, snap.widgetOptions, "MHS Today · updating…")
                    }
                    manager.updateAppWidget(id, views)
                }
            }
            if (any) schedule(context, nextMs) else context.getSystemService(AlarmManager::class.java).cancel(tickIntent(context))
        }

        private val DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

        /** The widget's views now, and when they next change (null: not before midnight's alarm). */
        private fun build(context: Context, snap: Snapshot, size: Bundle): Pair<RemoteViews, Long?> {
            val o = snap.widgetOptions
            val now = System.currentTimeMillis()
            val day = snap.timeline(o, now) ?: run {
                // nothing saved yet: the widget gets the (public) calendar itself, and is redrawn when it arrives
                app.mhstoday.common.SyncWorker.now(context)
                return message(context, o, "Getting the school calendar…") to now + 15 * 60_000
            }
            val entry = day.entries.firstOrNull() ?: return message(context, o, "MHS Today") to day.midnightMs
            val st = entry.state
            val fg = foreground(o.theme).toArgb()
            val accent = accentColor(o.accent, o.theme).toArgb()
            val dim = (fg and 0x00FFFFFF) or (0xC0 shl 24)

            val v = base(context, o)
            // smaller widgets drop the extra lines (portrait height; 0 = unknown, show everything)
            val height = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val roomy = height == 0 || height >= 120

            // date and day letter
            val date = st.now.date.format(DATE) + (st.day.dayLetter?.let { " · Day $it" } ?: "")
            v.setTextViewText(R.id.date, date)
            v.setTextColor(R.id.date, dim)
            v.setViewVisibility(R.id.date, if (o.date && roomy) View.VISIBLE else View.GONE)

            // the clock: on the school's time zone, as on the site
            val zone = day.zone.id
            val format = when {
                o.h24 && o.seconds -> "H:mm:ss"
                o.h24 -> "H:mm"
                o.seconds -> "h:mm:ss"
                else -> "h:mm"
            }
            for (id in intArrayOf(R.id.clock, R.id.ampm)) v.setString(id, "setTimeZone", zone)
            v.setCharSequence(R.id.clock, "setFormat12Hour", format)
            v.setCharSequence(R.id.clock, "setFormat24Hour", format)
            v.setTextColor(R.id.clock, fg)
            v.setCharSequence(R.id.ampm, "setFormat12Hour", "a")
            v.setCharSequence(R.id.ampm, "setFormat24Hour", "a")
            v.setTextColor(R.id.ampm, dim)
            v.setViewVisibility(R.id.ampm, if (o.h24) View.GONE else View.VISIBLE)

            // the block you're in
            v.setTextViewText(R.id.title, st.title)
            v.setTextColor(R.id.title, accent)
            val dot = st.block?.let { Bell.BLOCK_COLORS[it] }
            if (dot != null) v.setInt(R.id.dot, "setColorFilter", dot.toInt())
            v.setViewVisibility(R.id.dot, if (dot != null) View.VISIBLE else View.GONE)

            // the countdown: a Chronometer ticks it; "minutes only" shows when it ends instead (it can't round)
            val until = entry.untilMs
            if (until != null && until > now) {
                v.setViewVisibility(R.id.countdownRow, View.VISIBLE)
                if (o.minutes) {
                    val end = Instant.ofEpochMilli(until + snap.offsetMs).atZone(day.zone)
                    val at = end.format(DateTimeFormatter.ofPattern(if (o.h24) "H:mm" else "h:mm a", Locale.US))
                    v.setViewVisibility(R.id.countdown, View.GONE)
                    v.setTextViewText(R.id.leftLabel, "${st.leftLabel} · until $at")
                } else {
                    v.setViewVisibility(R.id.countdown, View.VISIBLE)
                    v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + (until - now), null, true)
                    v.setChronometerCountDown(R.id.countdown, true)
                    v.setTextColor(R.id.countdown, fg)
                    v.setTextViewText(R.id.leftLabel, st.leftLabel)
                }
                v.setTextColor(R.id.leftLabel, dim)
            } else {
                v.setViewVisibility(R.id.countdownRow, View.GONE)
                v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime(), null, false)
            }

            // what's next; with no more school today: when school is back, and your first class that day
            val up = if (until == null || until <= now) day.mode.upcoming(st.now.date) else null
            val off = until == null || until <= now
            val next = if (off) up?.let { "Back ${if (it.daysAway == 1) "tomorrow" else it.whenText}" + (it.day.dayLetter?.let { l -> " · Day $l" } ?: "") } ?: st.next
            else st.nextShort ?: st.next
            v.setTextViewText(R.id.next, next ?: "")
            v.setTextColor(R.id.next, if (off) fg else dim)
            v.setTextViewTextSize(R.id.next, android.util.TypedValue.COMPLEX_UNIT_SP, if (off) 16f else 13f)
            v.setViewVisibility(R.id.next, if (next != null && (off || (o.next && roomy))) View.VISIBLE else View.GONE)
            val first = up?.first?.let { "First: ${MoreWidgets.rowName(it)} · ${day.mode.fmtTime(it.start)}" }
            v.setTextViewText(R.id.first, first ?: "")
            v.setTextColor(R.id.first, dim)
            v.setViewVisibility(R.id.first, if (first != null && roomy) View.VISIBLE else View.GONE)

            return v to (entry.endMs ?: day.midnightMs)
        }

        /** The frame every state shares: the background, and a tap opens the app. */
        internal fun base(context: Context, o: Options, layout: Int = R.layout.widget_simple): RemoteViews {
            val v = RemoteViews(context.packageName, layout)
            v.setInt(android.R.id.background, "setBackgroundResource", when (o.theme) {
                "dark" -> R.drawable.widget_bg_dark
                "light" -> R.drawable.widget_bg_light
                else -> R.drawable.widget_bg_black
            })
            val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SIMPLE)
            v.setOnClickPendingIntent(
                android.R.id.background,
                PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
            return v
        }

        internal fun message(context: Context, o: Options, text: String): RemoteViews {
            val v = base(context, o)
            for (id in intArrayOf(R.id.date, R.id.clockRow, R.id.countdownRow, R.id.next, R.id.first, R.id.dot)) v.setViewVisibility(id, View.GONE)
            v.setTextViewText(R.id.title, text)
            v.setTextColor(R.id.title, accentColor(o.accent, o.theme).toArgb())
            return v
        }

        private fun tickIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, SimpleWidget::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /**
         * Redraw at the next bell. On time if the phone allows exact alarms (it does for this app on Android 13+,
         * which asks for USE_EXACT_ALARM); otherwise within a few minutes. Not a wake-up alarm: a phone that's
         * asleep redraws when it wakes, which is when someone can see the widget anyway.
         */
        private fun schedule(context: Context, atMs: Long?) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val pi = tickIntent(context)
            val now = System.currentTimeMillis()
            val at = maxOf((atMs ?: (now + 60 * 60_000)) + 1_000, now + 5_000) // a second after the bell
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
            try {
                if (exact) alarms.setExact(AlarmManager.RTC, at, pi) else alarms.setWindow(AlarmManager.RTC, at, 60_000, pi)
            } catch (e: SecurityException) {
                alarms.setWindow(AlarmManager.RTC, at, 60_000, pi)
            }
        }
    }
}
