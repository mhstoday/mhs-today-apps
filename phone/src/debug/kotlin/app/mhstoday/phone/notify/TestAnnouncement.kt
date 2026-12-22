package app.mhstoday.phone.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject

/** Debug builds only: a made-up new announcement, as if the site had just answered with it (see the debug manifest). */
class TestAnnouncement : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val a = JSONObject().put("id", System.currentTimeMillis().toString(16))
            .put("text", intent.getStringExtra("text") ?: "Test announcement").put("urgent", intent.getBooleanExtra("urgent", false))
        val prefs = context.getSharedPreferences("announcements", Context.MODE_PRIVATE)
        if (!prefs.contains("seen")) prefs.edit().putStringSet("seen", emptySet()).apply() // past the first quiet check
        Announcements.notifyNew(context, JSONArray().put(a))
    }
}
