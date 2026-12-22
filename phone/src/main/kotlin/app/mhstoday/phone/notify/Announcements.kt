package app.mhstoday.phone.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.mhstoday.phone.MainActivity
import app.mhstoday.phone.R
import app.mhstoday.shared.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * A notification for each new announcement an admin posts (Admin → Announcements; GET /api/notices, which
 * anyone can read). Checked about every 15 minutes with a connection, and each time the app opens. A paired
 * Wear OS watch shows them too (Android passes phone notifications on to it).
 *
 * The first check after installing only remembers what's already up, so nobody gets a pile of old ones.
 */
object Announcements {
    private const val CHANNEL = "announcements"
    private const val PREFS = "announcements"
    private const val SEEN = "seen"

    /** Looks for new announcements and notifies about them. False when the site couldn't be reached. */
    suspend fun check(context: Context): Boolean = withContext(Dispatchers.IO) {
        val list = try {
            JSONObject(Api.send("GET", "/api/notices", null)).optJSONArray("announcements")
        } catch (_: Exception) { return@withContext false } ?: return@withContext true
        notifyNew(context, list)
        true
    }

    /** Notifies about the announcements in [list] (the site's answer) that haven't been seen yet. */
    fun notifyNew(context: Context, list: org.json.JSONArray) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val first = !prefs.contains(SEEN)
        val seen = prefs.getStringSet(SEEN, emptySet())!!.toMutableSet()
        val fresh = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { it.optString("id").isNotEmpty() && it.optString("id") !in seen }
        if (!first) for (a in fresh) show(context, a)
        // remember what's up now (and forget ids that are gone, so the list stays small)
        val now = (0 until list.length()).mapNotNull { list.optJSONObject(it)?.optString("id")?.takeIf { id -> id.isNotEmpty() } }.toSet()
        prefs.edit().putStringSet(SEEN, now).apply()
    }

    private fun show(context: Context, a: JSONObject) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Announcements", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "School announcements posted on MHS Today"
            }
        )
        val urgent = a.optBoolean("urgent")
        val text = a.optString("text")
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_announcement)
            .setContentTitle(if (urgent) "Urgent announcement" else "Announcement")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(context).notify("announcement", a.optString("id").hashCode(), n) } catch (_: SecurityException) {}
    }

    /** Every 15 minutes (Android's shortest), when there's a connection. */
    fun schedule(context: Context) {
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "announcements", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Worker>(15, TimeUnit.MINUTES).setConstraints(net).build(),
        )
    }

    /** Once, as soon as there's a connection (when the app opens). */
    fun now(context: Context) {
        val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "announcements-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<Worker>().setConstraints(net).build(),
        )
    }

    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result = if (check(applicationContext)) Result.success() else Result.retry()
    }
}
