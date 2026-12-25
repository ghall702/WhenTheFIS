package uk.georgehall.whenthefis

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.push.Notifier
import uk.georgehall.whenthefis.sync.SyncScheduler
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltAndroidApp
class WhenTheFApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notifier: Notifier
    @Inject lateinit var sync: SyncScheduler
    @Inject lateinit var store: SessionStore
    @Inject lateinit var nowBar: uk.georgehall.whenthefis.push.NowBar

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        uk.georgehall.whenthefis.ui.theme.Themes.current = uk.georgehall.whenthefis.ui.theme.Themes.byId(store.themeId)
        uk.georgehall.whenthefis.core.ServerFlags.load(store)
        notifier.createChannels()
        if (store.current != null) sync.schedulePeriodic()
        // Put "What's next" back whenever the app's process starts (e.g. after it was killed).
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { nowBar.refresh(force = true) }
        }
        uk.georgehall.whenthefis.update.UpdateWorker.schedule(this)
    }
}
