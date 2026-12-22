package app.mhstoday.phone

import android.app.Application
import app.mhstoday.common.ClassTimer
import app.mhstoday.common.Repo
import app.mhstoday.common.SyncWorker
import app.mhstoday.phone.data.SiteData
import app.mhstoday.phone.widget.SimpleWidget
import app.mhstoday.shared.Api

class PhoneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Api.userAgent = "MHS-Today/${BuildConfig.VERSION_NAME} (Android)"
        // redraw the home-screen widgets whenever the data, options or sign-in change
        var wasSignedIn = Repo.get(this).state.value.signedIn
        Repo.onChanged = {
            SimpleWidget.updateAll(it)
            ClassTimer.update(it)
            // just signed out (or the session ended): the pages' saved copies were this account's. Only then:
            // every sync comes through here, and wiping each time left signed-out pages with no offline copy.
            val signedIn = Repo.get(it).state.value.signedIn
            if (wasSignedIn && !signedIn) SiteData.get(it).forget()
            wasSignedIn = signedIn
        }
        SyncWorker.schedule(this)
        app.mhstoday.phone.notify.Announcements.schedule(this) // a notification for each new announcement
        ClassTimer.update(this) // the optional class timer, if it is on
    }
}
