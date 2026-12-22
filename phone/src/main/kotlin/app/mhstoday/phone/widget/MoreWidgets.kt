package app.mhstoday.phone.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import app.mhstoday.common.Snapshot
import app.mhstoday.common.SyncWorker
import app.mhstoday.phone.R
import app.mhstoday.phone.ui.accentColor
import app.mhstoday.phone.ui.foreground
import app.mhstoday.shared.Bell
import app.mhstoday.shared.ScheduleRow
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The day's blocks on the home screen: every block with its times and the one you're in; after school, the next school day. */
class ScheduleWidget : MhsWidget()

/** The week ahead on the home screen: each weekday's letter, days off and unusual schedules. */
class WeekWidget : MhsWidget()

/** Both are drawn (and redrawn at each bell) together with the first widget: see SimpleWidget.updateAll. */
open class MhsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = SimpleWidget.updateAll(context)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) =
        SimpleWidget.updateAll(context)
    override fun onDisabled(context: Context) = SimpleWidget.updateAll(context)
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) SimpleWidget.updateAll(context) else super.onReceive(context, intent)
    }
}

internal object MoreWidgets {
    private val DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.US)

    /** "Hour 3 – Chemistry" -> "Chemistry"; "Hour 3" stays; "B Lunch · if it's yours" -> "B Lunch" */
    fun rowName(r: ScheduleRow): String {
        val cut = r.name.indexOf(" – ")
        if (cut >= 0) return r.name.substring(cut + 3).let { if (it == "out of school") r.name else it }
        return r.name.removeSuffix(" · if it's yours")
    }

    private fun bold(text: String) = SpannableString(text).apply { setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }

    fun schedule(context: Context, snap: Snapshot, size: Bundle): Pair<RemoteViews, Long?> {
        val o = snap.widgetOptions
        val now = System.currentTimeMillis()
        val day = snap.timeline(o, now) ?: run {
            SyncWorker.now(context)
            return SimpleWidget.message(context, o, "Getting the school calendar…") to now + 15 * 60_000
        }
        val entry = day.entries.firstOrNull() ?: return SimpleWidget.message(context, o, "MHS Today") to day.midnightMs
        val st = entry.state
        val fg = foreground(o.theme).toArgb()
        val accent = accentColor(o.accent, o.theme).toArgb()
        val dim = (fg and 0x00FFFFFF) or (0xB0 shl 24)
        val faded = (fg and 0x00FFFFFF) or (0x70 shl 24)
        val v = SimpleWidget.base(context, o, R.layout.widget_schedule)

        val until = entry.untilMs
        val on = until != null && until > now
        val up = if (on) null else day.mode.upcoming(st.now.date)
        val rows: List<ScheduleRow>
        if (on) {
            v.setTextViewText(R.id.head, listOfNotNull(st.now.date.format(DATE), st.day.dayLetter?.let { "Day $it" }, st.scheduleName.ifEmpty { null }).joinToString(" · "))
            v.setTextViewText(R.id.sub, if (st.leftLabel == "left") "left in ${st.short}" else st.leftLabel)
            v.setViewVisibility(R.id.countdown, View.VISIBLE)
            v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + (until!! - now), null, true)
            v.setChronometerCountDown(R.id.countdown, true)
            v.setTextColor(R.id.countdown, fg)
            rows = st.schedule
        } else {
            val offTitle = if (st.day.schoolDay) "School\u2019s out" else listOf(st.short, st.day.label).filter { it.isNotEmpty() }.joinToString(" · ")
            v.setViewVisibility(R.id.countdown, View.GONE)
            v.setChronometer(R.id.countdown, SystemClock.elapsedRealtime(), null, false)
            if (up != null) {
                v.setTextViewText(R.id.head, listOfNotNull(up.whenText, up.day.dayLetter?.let { "Day $it" }, up.scheduleName.ifEmpty { null }).joinToString(" · "))
                v.setTextViewText(R.id.sub, offTitle + (up.first?.let { " · first bell ${day.mode.fmtTime(it.start)}" } ?: ""))
            } else {
                v.setTextViewText(R.id.head, offTitle)
                v.setTextViewText(R.id.sub, "No more school days on the calendar")
            }
            rows = up?.rows ?: emptyList()
        }
        v.setTextColor(R.id.head, accent)
        v.setTextColor(R.id.sub, dim)

        // as many blocks as fit (portrait height; 0 = unknown), starting at the one you're in
        val height = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        val room = if (height == 0) 6 else maxOf(2, (height - 72) / 24)
        val list = if (rows.size > room) rows.filter { !it.name.endsWith("if it's yours") } else rows
        val from = if (list.size > room) minOf(list.indexOfFirst { !it.done }.coerceAtLeast(0), list.size - room) else 0
        v.removeAllViews(R.id.rows)
        for (r in list.drop(from).take(room)) {
            val line = RemoteViews(context.packageName, R.layout.widget_row)
            val color = r.block?.let { Bell.BLOCK_COLORS[it] }?.toInt() ?: 0xFF6B6B6B.toInt()
            line.setInt(R.id.bar, "setColorFilter", color)
            line.setTextViewText(R.id.time, day.mode.fmtTime(r.start))
            line.setTextColor(R.id.time, if (r.done) faded else dim)
            line.setTextViewText(R.id.name, if (r.now) bold(rowName(r)) else rowName(r))
            line.setTextColor(R.id.name, if (r.now) accent else if (r.done) faded else fg)
            line.setTextViewText(R.id.end, if (r.now) "until ${day.mode.fmtTime(r.end)}" else day.mode.fmtTime(r.end))
            line.setTextColor(R.id.end, if (r.now) accent else faded)
            if (r.now) line.setInt(R.id.row, "setBackgroundResource", R.drawable.widget_row_now)
            v.addView(R.id.rows, line)
        }
        return v to (entry.endMs ?: day.midnightMs)
    }

    fun week(context: Context, snap: Snapshot, size: Bundle): Pair<RemoteViews, Long?> {
        val o = snap.widgetOptions
        val now = System.currentTimeMillis()
        val day = snap.timeline(o, now) ?: run {
            SyncWorker.now(context)
            return SimpleWidget.message(context, o, "Getting the school calendar…") to now + 15 * 60_000
        }
        val entry = day.entries.firstOrNull() ?: return SimpleWidget.message(context, o, "MHS Today") to day.midnightMs
        val st = entry.state
        val fg = foreground(o.theme).toArgb()
        val accent = accentColor(o.accent, o.theme).toArgb()
        val dim = (fg and 0x00FFFFFF) or (0xB0 shl 24)
        val bg = when (o.theme) { "light" -> 0xFFF4F6FB.toInt(); "dark" -> 0xFF0B1636.toInt(); else -> 0xFF000000.toInt() }
        val v = SimpleWidget.base(context, o, R.layout.widget_week)
        v.setTextColor(R.id.head, accent)
        val today = if (st.day.schoolDay) listOfNotNull(st.day.dayLetter?.let { "Day $it" }, st.scheduleName.ifEmpty { null }).joinToString(" · ")
        else listOf(st.short, st.day.label).filter { it.isNotEmpty() }.joinToString(" · ")
        v.setTextViewText(R.id.sub, today)
        v.setTextColor(R.id.sub, dim)
        val roomy = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).let { it == 0 || it >= 130 }
        v.removeAllViews(R.id.days)
        for ((info, name) in day.mode.weekdays(st.now.date)) {
            val isToday = info.date == st.now.date
            val lit = isToday && info.schoolDay
            val col = RemoteViews(context.packageName, R.layout.widget_week_day)
            col.setTextViewText(R.id.weekday, info.date.format(WEEKDAY).uppercase(Locale.US))
            col.setTextColor(R.id.weekday, if (isToday) accent else dim)
            col.setInt(R.id.circle, "setColorFilter", if (lit) accent else fg)
            col.setInt(R.id.circle, "setImageAlpha", if (lit) 255 else 34)
            col.setTextViewText(R.id.letter, info.dayLetter?.toString() ?: "–")
            col.setTextColor(R.id.letter, if (lit) bg else if (info.schoolDay) fg else dim)
            col.setTextViewText(R.id.number, info.date.dayOfMonth.toString())
            col.setTextColor(R.id.number, fg)
            val label = if (info.schoolDay) (if (name == "Regular") "" else name) else info.label.ifEmpty { "No school" }
            col.setTextViewText(R.id.label, label)
            col.setTextColor(R.id.label, dim)
            col.setViewVisibility(R.id.label, if (roomy) View.VISIBLE else View.GONE)
            v.addView(R.id.days, col)
        }
        return v to day.midnightMs
    }
}
