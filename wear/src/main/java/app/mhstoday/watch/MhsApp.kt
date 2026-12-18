package app.mhstoday.watch

import android.app.Application
import app.mhstoday.shared.Api

class MhsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Api.userAgent = "MHS-Today-Watch/${BuildConfig.VERSION_NAME} (Wear OS)"
        SyncWorker.schedule(this)
    }
}
