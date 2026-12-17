package app.mhstoday.watch

import android.app.Application

class MhsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SyncWorker.schedule(this)
    }
}
