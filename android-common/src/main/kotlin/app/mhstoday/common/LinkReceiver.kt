package app.mhstoday.common

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Signs the app in from a computer, over adb. Google sign-in can't happen inside the app, so you sign in
 * to mhstoday.com on the computer and hand the app that session (the action is the app's ID + ".LINK"):
 *
 *   adb shell am broadcast -a app.mhstoday.phone.LINK -p app.mhstoday.phone --es token <value>
 *
 * (on the phone or the watch: both apps are app.mhstoday.phone, and signing one in signs the other in too)
 *
 * (wear/tools/link-watch.sh does this). Only adb can send it: the receiver needs the DUMP permission,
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
            } finally {
                pending.finish()
            }
        }
    }
}
