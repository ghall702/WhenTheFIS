package uk.georgehall.whenthefis

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.push.Notifier
import uk.georgehall.whenthefis.sync.SyncScheduler
import javax.inject.Inject

@HiltAndroidApp
class WhenTheFApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notifier: Notifier
    @Inject lateinit var sync: SyncScheduler
    @Inject lateinit var store: SessionStore

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        uk.georgehall.whenthefis.ui.theme.Themes.current = uk.georgehall.whenthefis.ui.theme.Themes.byId(store.themeId)
        uk.georgehall.whenthefis.core.ServerFlags.load(store)
        notifier.createChannels()
        if (store.current != null) sync.schedulePeriodic()
        uk.georgehall.whenthefis.update.UpdateWorker.schedule(this)
    }
}
