package uk.georgehall.whenthefis.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.repo.AccountRepository
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.push.PushTokens
import uk.georgehall.whenthefis.widget.WidgetUpdater
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Full refresh of the local cache from /bootstrap (silent "sync" pushes, periodic refresh, app start). */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val hub: HubRepository,
    private val store: SessionStore,
    private val widgets: WidgetUpdater,
    private val tokens: uk.georgehall.whenthefis.push.PushTokens,
    private val account: uk.georgehall.whenthefis.data.repo.AccountRepository,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (store.current == null) return Result.success()
        val r = hub.bootstrap(UkTime.todayIso())
        // Self-healing push: once a day (or whenever the token changed) tell the server this phone's token again,
        // so a registration lost on the server, or a token Google rotated quietly, never leaves the phone deaf.
        runCatching {
            val stale = System.currentTimeMillis() - store.lastDeviceRegisterAt > 24 * 3_600_000L
            val t = tokens.fetch()
            if (t != null && (stale || t != store.fcmTokenSent || store.serverDeviceId == null)) {
                account.registerDevice(t).onSuccess { store.lastDeviceRegisterAt = System.currentTimeMillis() }
            }
        }
        widgets.updateAll()
        return if (r.isSuccess) Result.success() else if (runAttemptCount < 4) Result.retry() else Result.failure()
    }
}

/** Every 15 minutes in the background: GET /sync, and a refetch (Room + widgets) only when something changed. */
@HiltWorker
class SyncCheckWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val live: LiveSync,
    private val store: SessionStore,
    private val tokens: uk.georgehall.whenthefis.push.PushTokens,
    private val account: uk.georgehall.whenthefis.data.repo.AccountRepository,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (store.current == null) return Result.success()
        // A new UK day (or the midnight job): refetch whatever the stamp says, so the widget rolls over.
        val day = uk.georgehall.whenthefis.core.UkTime.todayIso()
        val newDay = store.lastCheckDay != day
        val ok = live.check(force = newDay || inputData.getBoolean("force", false))
        if (ok) store.lastCheckDay = day
        if (inputData.getBoolean("midnight", false)) SyncScheduler.scheduleMidnight(applicationContext)
        // Daily push re-registration (every account, the kitchen one included: sync pings need no permission).
        runCatching {
            val t = tokens.fetch()
            if (t != null && (System.currentTimeMillis() - store.lastDeviceRegisterAt > 24 * 3_600_000L || t != store.fcmTokenSent || store.serverDeviceId == null)) {
                account.registerDevice(t)
            }
        }
        return if (ok || runAttemptCount >= 2) Result.success() else Result.retry()
    }
}

/** Sends queued ticks / snoozes (from the app, notification buttons or the widget), then refreshes today. */
@HiltWorker
class OutboxWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val hub: HubRepository,
    private val widgets: WidgetUpdater,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val done = hub.flushOutbox()
        if (!done) return Result.retry()
        hub.refreshBoard(UkTime.todayIso())
        widgets.updateAll()
        return Result.success()
    }
}

/** Registers the FCM token with POST /devices. */
@HiltWorker
class RegisterDeviceWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val account: AccountRepository,
    private val store: SessionStore,
    private val tokens: PushTokens,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (store.current == null) return Result.success()
        val token = inputData.getString("token") ?: tokens.fetch() ?: return Result.success()
        return if (account.registerDevice(token).isSuccess) Result.success() else Result.retry()
    }
}

@Singleton
class SyncScheduler @Inject constructor(@ApplicationContext private val ctx: Context) {
    companion object {
        /** A refresh just after the next UK midnight, so widgets and lists show the new day. */
        fun scheduleMidnight(ctx: Context) {
            val now = uk.georgehall.whenthefis.core.UkTime.now()
            val next = now.toLocalDate().plusDays(1).atTime(0, 2).atZone(uk.georgehall.whenthefis.core.UkTime.ZONE)
            val delay = java.time.Duration.between(now, next).toMillis().coerceAtLeast(60_000L)
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "midnight", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SyncCheckWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(androidx.work.workDataOf("force" to true, "midnight" to true))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
            )
        }
    }

    private val wm get() = WorkManager.getInstance(ctx)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun syncNow() {
        wm.enqueueUniqueWork(
            "sync", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build(),
        )
    }

    fun flushOutbox() {
        wm.enqueueUniqueWork(
            "outbox", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<OutboxWorker>().setConstraints(online)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS).build(),
        )
    }

    fun registerDevice(token: String? = null) {
        val b = OneTimeWorkRequestBuilder<RegisterDeviceWorker>().setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
        if (token != null) b.setInputData(androidx.work.workDataOf("token" to token))
        wm.enqueueUniqueWork("register-device", ExistingWorkPolicy.REPLACE, b.build())
    }

    fun schedulePeriodic() {
        wm.cancelUniqueWork("periodic-sync") // the old hourly full refresh
        scheduleMidnight(ctx)
        wm.enqueueUniquePeriodicWork(
            "periodic-check", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<SyncCheckWorker>(15, TimeUnit.MINUTES).setConstraints(online).build(),
        )
    }

    fun cancelAll() = wm.cancelAllWork()
}
