package app.mhstoday.watch

import android.app.Application
import app.mhstoday.common.Repo
import app.mhstoday.common.SyncWorker
import app.mhstoday.shared.Api

class MhsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Api.userAgent = "MHS-Today-Watch/${BuildConfig.VERSION_NAME} (Wear OS)"
        // redraw the tile and complication whenever the data, options or sign-in change
        Repo.onChanged = { SimpleTileService.refresh(it) }
        SyncWorker.schedule(this)
    }
}
