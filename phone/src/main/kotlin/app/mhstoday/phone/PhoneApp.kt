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
        Repo.onChanged = {
            SimpleWidget.updateAll(it)
            ClassTimer.update(it)
            // signed out (or the session ended): the pages' saved copies were this account's
            if (!Repo.get(it).state.value.signedIn) SiteData.get(it).forget()
        }
        SyncWorker.schedule(this)
        ClassTimer.update(this) // the optional class timer, if it is on
    }
}
