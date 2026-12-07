package uk.georgehall.whenthefis.update

import android.content.Context
import android.net.ConnectivityManager
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.push.Notifier
import java.util.concurrent.TimeUnit

/** Daily background check for a newer APK; notifies once per version and can pre-download on Wi-Fi. */
@HiltWorker
class UpdateWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val updater: AppUpdater,
    private val store: SessionStore,
    private val notifier: Notifier,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!store.autoUpdateCheck) return Result.success()
        val m = updater.checkIfDue(force = true) ?: return Result.success()
        if (store.autoUpdateDownload && !isMetered()) updater.predownload(m)
        if (store.notifiedUpdateCode < m.versionCode) {
            notifier.showUpdateAvailable(m.versionName, m.notes, m.isRequiredFor(updater.currentVersionCode))
            store.notifiedUpdateCode = m.versionCode
        }
        return Result.success()
    }

    private fun isMetered() = applicationContext.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true

    companion object {
        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "update-check", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }
    }
}
