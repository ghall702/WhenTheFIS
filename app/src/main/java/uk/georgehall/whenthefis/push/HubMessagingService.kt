package uk.georgehall.whenthefis.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.sync.SyncScheduler
import javax.inject.Inject

/** Receives the backend's data-only FCM messages. */
@AndroidEntryPoint
class HubMessagingService : FirebaseMessagingService() {
    @Inject lateinit var notifier: Notifier
    @Inject lateinit var sync: SyncScheduler
    @Inject lateinit var store: SessionStore
    @Inject lateinit var dao: uk.georgehall.whenthefis.data.local.HubDao
    @Inject lateinit var live: uk.georgehall.whenthefis.sync.LiveSync
    @Inject lateinit var goodStuff: uk.georgehall.whenthefis.data.repo.GoodStuffRepository

    override fun onNewToken(token: String) {
        if (store.current != null) sync.registerDevice(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (store.current == null) return
        val data = message.data
        when (data["type"]) {
            "sync" -> {
                // Ideas and memories arrive as scope good_stuff; appointment changes as task. Open screens refetch on either.
                if (data["scope"] == "good_stuff" || data["scope"] == "task") goodStuff.notifyChanged()
                // Never a notification. App on screen: refetch here and now; otherwise an expedited background job.
                if (data["scope"] != "good_stuff") { if (live.visible) live.poke(force = true) else sync.syncNow() }
            }
            null, "" -> message.notification?.let { n ->
                notifier.show(PushPayload(type = "summary", title = n.title ?: "When The F Is", body = n.body.orEmpty(), channel = Notifier.CH_SUMMARIES))
            }
            else -> {
                var p = PushPayload.from(data)
                // The Now Bar countdown needs the due time; the push may not carry it, the cache usually does.
                if (p.isTaskReminder && p.dueTime == null && p.taskId != null && p.dueDate != null) {
                    val t = runCatching { kotlinx.coroutines.runBlocking { dao.dueTimeFor(p.taskId!!, p.dueDate!!) } }.getOrNull()
                    if (t != null) p = p.copy(dueTime = t.take(5))
                }
                // A repeat nudge stays until the next one is due (plus a little slack in case it's late), rather than
                // the server's one hour, so there's always one showing until the job's ticked.
                if (p.repeat && p.taskId != null) {
                    val every = runCatching { kotlinx.coroutines.runBlocking { dao.task(p.taskId!!)?.reminderRepeatMinutes } }.getOrNull()
                    if (every != null && every > 0) p = p.copy(expiresIn = (every + 10) * 60L)
                }
                notifier.show(p)
                // Keep the cached board and unread badge in step with what the server just told us.
                sync.syncNow()
            }
        }
    }
}
