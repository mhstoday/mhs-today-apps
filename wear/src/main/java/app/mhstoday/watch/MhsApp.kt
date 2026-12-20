package app.mhstoday.watch

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import app.mhstoday.common.ClassTimer
import app.mhstoday.common.Repo
import app.mhstoday.common.SyncWorker
import app.mhstoday.shared.Api

class MhsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Api.userAgent = "MHS-Today-Watch/${BuildConfig.VERSION_NAME} (Wear OS)"
        // redraw the tile and complication whenever the data, options or sign-in change
        Repo.onChanged = { SimpleTileService.refresh(it); ClassTimer.update(it) }
        // on the watch the class timer is an Ongoing Activity: it also shows on the watch face and in Recents
        ClassTimer.decorate = { ctx, builder, st, untilMs ->
            val touch = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val status = Status.Builder()
                .addTemplate("#t#")
                // time zero = the bell, in the future, so the timer counts down
                .addPart("t", if (untilMs != null) Status.TimerPart(untilMs) else Status.TextPart(st.short))
                .build()
            OngoingActivity.Builder(ctx, ClassTimer.ID, builder)
                .setStaticIcon(app.mhstoday.common.R.drawable.ic_class_timer)
                .setStatus(status).setTouchIntent(touch).setTitle(st.short)
                .build().apply(ctx)
        }
        ClassTimer.update(this)
        SyncWorker.schedule(this)
    }
}
