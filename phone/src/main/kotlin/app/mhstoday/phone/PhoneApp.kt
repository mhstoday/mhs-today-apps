package app.mhstoday.phone

import android.app.Application
import app.mhstoday.common.Repo
import app.mhstoday.common.SyncWorker
import app.mhstoday.phone.widget.SimpleWidget
import app.mhstoday.shared.Api

class PhoneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Api.userAgent = "MHS-Today/${BuildConfig.VERSION_NAME} (Android)"
        // redraw the home-screen widgets whenever the data, options or sign-in change
        Repo.onChanged = { SimpleWidget.updateAll(it) }
        SyncWorker.schedule(this)
    }
}
