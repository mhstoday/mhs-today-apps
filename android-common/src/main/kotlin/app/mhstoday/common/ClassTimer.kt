package app.mhstoday.common

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.mhstoday.shared.Bell
import app.mhstoday.shared.SimpleMode
import app.mhstoday.shared.SimpleState

/**
 * The optional **class timer**: while it's on (Options → "Show class and time left"), an ongoing notification
 * names the class you're in and counts down to the bell, with what's next. On Android 16+ it asks to be a *Live
 * Update* (the status-bar chip and lock screen, like Apple's Live Activities); on older Android it's an ongoing
 * notification with a ticking countdown; on a Wear OS watch the app adds an Ongoing Activity so it shows on
 * the watch face (see [decorate]). It's worked out from the saved copy, so it needs no connection. It is OFF
 * until the person turns it on, and turning it off removes it at once.
 */
object ClassTimer {
    private const val CHANNEL = "class_timer"
    const val ID = 4101
    private const val ACTION = "app.mhstoday.common.CLASS_TIMER_TICK"
    private const val BEFORE_SCHOOL_LEAD_MIN = 30.0

    /** Set by the watch app: wraps the notification as a Wear OS Ongoing Activity. Return true if it posted it itself. */
    @Volatile var decorate: ((Context, NotificationCompat.Builder, SimpleState, Long?) -> Unit)? = null

    /** Android 13+ asks before an app may post notifications. */
    fun needsPermission(context: Context) =
        Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** Brings the notification and the next alarm in line with the saved options and clock. Safe to call any time. */
    fun update(context: Context) {
        val app = context.applicationContext
        val nm = app.getSystemService(NotificationManager::class.java)
        val snap = Repo.get(app).state.value
        if (!snap.options.liveTimer || needsPermission(app) || snap.calendar == null) {
            nm.cancel(ID); cancelAlarm(app); return
        }
        val tl = snap.timeline(snap.options) ?: run { nm.cancel(ID); return }
        val e = tl.entries.firstOrNull() ?: run { nm.cancel(ID); return }
        val st = e.state
        val left = st.left
        val now = System.currentTimeMillis()
        val show = left != null && (st.current != null || st.leftLabel == "until the bell" ||
            (st.leftLabel == "until school starts" && left <= BEFORE_SCHOOL_LEAD_MIN))
        val bell = e.endMs ?: tl.midnightMs
        if (!show) {
            nm.cancel(ID)
            // before school: wake when it's time to show; otherwise at the next bell
            val u = e.untilMs
            val wake = if (st.leftLabel == "until school starts" && u != null)
                (u - (BEFORE_SCHOOL_LEAD_MIN * 60_000).toLong()).coerceAtLeast(now + 1000) else bell
            schedule(app, minOf(wake, bell))
            return
        }
        ensureChannel(nm)
        val until = e.untilMs ?: bell
        val b = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_class_timer)
            .setContentTitle(titleFor(st))
            .setContentText(subtitle(st))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setShowWhen(true).setWhen(until).setUsesChronometer(true).setChronometerCountDown(true)
            .setLocalOnly(true) // the watch makes its own: don't show the phone's twice
            .setContentIntent(launchIntent(app))
        progress(st)?.let { (max, cur) -> b.setProgress(max, cur, false) }
        // Android 16: ask to be a Live Update (promoted ongoing notification)
        b.extras.putBoolean("android.requestPromotedOngoing", true)
        decorate?.invoke(app, b, st, until)
        val n = b.build()
        n.flags = n.flags or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR
        try { nm.notify(ID, n) } catch (_: SecurityException) { }
        // a minute-by-minute refresh keeps the progress bar moving; at a bell, the class changes
        schedule(app, minOf(bell, now + 60_000))
    }

    /** The notification's title: "Hour 3 – Chemistry". */
    fun titleFor(st: SimpleState) = st.title

    private fun subtitle(st: SimpleState): String {
        val left = st.left?.let { SimpleMode.minutesText(it) + " " + st.leftLabel } ?: ""
        return listOfNotNull(left.ifEmpty { null }, st.next).joinToString(" · ")
    }

    /** (max, progress) in seconds of the block, when the countdown is the block's own. */
    private fun progress(st: SimpleState): Pair<Int, Int>? {
        val p = st.current ?: return null
        val left = st.left ?: return null
        val start = Bell.toMinutes(p.start).toDouble(); val end = Bell.toMinutes(p.end).toDouble()
        if (end <= start || Math.abs((end - st.now.minutes) - left) > 0.05) return null // lunch or a passing period
        return ((end - start) * 60).toInt() to ((st.now.minutes - start) * 60).toInt().coerceIn(0, ((end - start) * 60).toInt())
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Class timer", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows the class you're in and the time left until the bell"
                setShowBadge(false)
            }
        )
    }

    private fun launchIntent(context: Context): PendingIntent {
        val i = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
        return PendingIntent.getActivity(context, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, Receiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun cancelAlarm(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context))
    }

    private fun schedule(context: Context, atMs: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(context)
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        }
    }

    /** Alarm, reboot, update, clock or time-zone change: bring the timer up to date. */
    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (Repo.get(context).state.value.options.liveTimer) update(context)
        }
    }
}
