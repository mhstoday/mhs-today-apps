package app.mhstoday.common

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit

/**
 * Keeps the phone and the watch signed in together, over the watch's own connection to the phone (the
 * Wearable Data Layer: Bluetooth or Wi-Fi, encrypted, and only between apps with this app's ID and signing
 * key, which is why the phone app and the watch app share both).
 *
 * Each device keeps one item at [PATH]: its session ("" when signed out) and when it last changed. Signing
 * in or out on one device writes its item; the other takes the newer one (signing in with the same session,
 * or signing out too). A session that simply ran out isn't sent: the other device finds out by itself.
 */
object SessionSync {
    const val PATH = "/session"
    private const val KEY_SESSION = "session"
    private const val KEY_AT = "at"
    private const val PREF_AT = "sessionAt" // when this device's session last changed (or was taken from the other)

    private fun prefs(context: Context) = context.getSharedPreferences("mhs", Context.MODE_PRIVATE)

    /** Tells the other device: signed in with [session], or signed out (null). Quietly does nothing with no watch / phone. */
    fun publish(context: Context, session: String?, at: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(PREF_AT, at).apply()
        try {
            val req = PutDataMapRequest.create(PATH).apply {
                dataMap.putString(KEY_SESSION, session ?: "")
                dataMap.putLong(KEY_AT, at)
            }.asPutDataRequest().setUrgent()
            Tasks.await(Wearable.getDataClient(context).putDataItem(req), 20, TimeUnit.SECONDS)
        } catch (_: Exception) { /* no Google Play services, or no paired device */ }
    }

    /**
     * On each sync: takes the other device's newer sign-in or sign-out (if it changed while this app wasn't
     * running), and makes sure this device's own item is there (a device signed in before syncing existed).
     */
    suspend fun catchUp(context: Context, repo: Repo) {
        val items = try {
            val buffer = Tasks.await(Wearable.getDataClient(context).getDataItems(Uri.parse("wear://*$PATH")), 20, TimeUnit.SECONDS)
            val mine = Tasks.await(Wearable.getNodeClient(context).localNode, 20, TimeUnit.SECONDS).id
            try {
                buffer.filter { it.uri.host != mine }.map { DataMapItem.fromDataItem(it).dataMap }
                    .map { it.getString(KEY_SESSION, "") to it.getLong(KEY_AT) }
            } finally { buffer.release() }
        } catch (_: Exception) { return }
        items.maxByOrNull { it.second }?.let { (session, at) -> apply(context, repo, session, at) }
        if (prefs(context).getLong(PREF_AT, 0) == 0L && repo.session != null) publish(context, repo.session)
    }

    /** The other device signed in or out at [at]: do the same, unless this device changed since. */
    private suspend fun apply(context: Context, repo: Repo, session: String, at: Long) {
        if (at <= prefs(context).getLong(PREF_AT, 0)) return
        if (session.isEmpty()) {
            if (repo.session != null) repo.signedOutElsewhere()
            prefs(context).edit().putLong(PREF_AT, at).apply()
        } else if (session != repo.session) {
            // only counts once mhstoday.com agrees (offline: tried again at the next sync)
            if (repo.link(session, share = false) is Repo.LinkResult.Linked) prefs(context).edit().putLong(PREF_AT, at).apply()
        } else prefs(context).edit().putLong(PREF_AT, at).apply()
    }

    /** Woken by Google Play services when the other device's item changes, even with the app closed. */
    class Listener : WearableListenerService() {
        override fun onDataChanged(events: DataEventBuffer) {
            val changes = events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == PATH }
                .map { DataMapItem.fromDataItem(it.dataItem).dataMap }
                .map { it.getString(KEY_SESSION, "") to it.getLong(KEY_AT) }
            val newest = changes.maxByOrNull { it.second } ?: return
            // (this runs on a background thread of the service's own)
            runBlocking { apply(this@Listener, Repo.get(this@Listener), newest.first, newest.second) }
        }
    }
}
