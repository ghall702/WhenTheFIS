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

    override fun onNewToken(token: String) {
        if (store.current != null) sync.registerDevice(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (store.current == null) return
        val data = message.data
        when (data["type"]) {
            "sync" -> sync.syncNow()
            null, "" -> message.notification?.let { n ->
                notifier.show(PushPayload(type = "summary", title = n.title ?: "When The F Is", body = n.body.orEmpty(), channel = Notifier.CH_SUMMARIES))
            }
            else -> {
                notifier.show(PushPayload.from(data))
                // Keep the cached board and unread badge in step with what the server just told us.
                sync.syncNow()
            }
        }
    }
}
