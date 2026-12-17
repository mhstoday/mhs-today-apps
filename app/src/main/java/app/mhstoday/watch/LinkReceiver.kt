package app.mhstoday.watch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.mhstoday.watch.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Signs the watch in from a computer, over adb. The watch has no browser to sign in to Google with, so
 * you sign in to mhstoday.com on the computer and hand the watch that session:
 *
 *   adb shell am broadcast -a app.mhstoday.watch.LINK -n app.mhstoday.watch/.LinkReceiver --es token <value>
 *
 * (tools/link-watch.sh and .ps1 do this). Only adb can send it: the receiver needs the DUMP permission,
 * which the shell has and other apps don't. adb prints the answer ("Signed in as …" or what went wrong).
 */
class LinkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = Repo.get(context)
                val message = if (intent.getBooleanExtra("signout", false)) {
                    repo.signOut(); "Signed out"
                } else when (val r = repo.link(intent.getStringExtra("token"))) {
                    is Repo.LinkResult.Linked -> "Signed in as ${r.name}"
                    is Repo.LinkResult.Failed -> "Not signed in: ${r.message}"
                }
                pending.resultCode = if (message.startsWith("Not")) 1 else 0
                pending.resultData = message
                SimpleTileService.refresh(context)
            } finally {
                pending.finish()
            }
        }
    }
}
