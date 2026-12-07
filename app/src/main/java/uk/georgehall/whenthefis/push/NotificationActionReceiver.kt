package uk.georgehall.whenthefis.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.sync.SyncScheduler
import uk.georgehall.whenthefis.widget.WidgetUpdater
import javax.inject.Inject

/** "Done" and "Snooze 15m" buttons on reminder notifications: no app launch, sent via WorkManager. */
@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {
    @Inject lateinit var hub: HubRepository
    @Inject lateinit var sync: SyncScheduler
    @Inject lateinit var notifier: Notifier
    @Inject lateinit var widgets: WidgetUpdater
    @Inject lateinit var store: uk.georgehall.whenthefis.core.SessionStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getStringExtra(Notifier.EXTRA_TASK) ?: return
        val date = intent.getStringExtra(Notifier.EXTRA_DATE) ?: return
        val profile = intent.getStringExtra(Notifier.EXTRA_PROFILE)
        notifier.cancel(intent.getIntExtra(Notifier.EXTRA_NOTIF_ID, 0))
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    // On the kitchen account, a per-person reminder's Done is that person's own tick.
                    Notifier.ACTION_DONE -> { hub.setDone(taskId, date, profile, true, completedBy = profile?.takeIf { store.isKiosk }); buzz(context) }
                    Notifier.ACTION_SNOOZE -> hub.enqueueSnooze(taskId, date, profile, 15)
                }
                sync.flushOutbox()
                widgets.updateAll()
            } finally {
                pending.finish()
            }
        }
    }

    private fun buzz(ctx: Context) {
        val v = ctx.getSystemService(Vibrator::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        else v.vibrate(VibrationEffect.createOneShot(40, 255))
    }
}
