package uk.georgehall.whenthefis.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import uk.georgehall.whenthefis.MainActivity
import uk.georgehall.whenthefis.R
import uk.georgehall.whenthefis.ui.theme.colourFor
import androidx.compose.ui.graphics.toArgb
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Data carried by every visible push (payload v1; all values are strings on the wire). The server decides when
 * a notification fires and what it says: the app shows title/body as sent, in the channel it names, and ignores
 * anything it doesn't recognise. Later payload versions only add fields.
 */
data class PushPayload(
    val type: String,
    val notificationId: String? = null,
    val title: String,
    val body: String,
    val taskId: String? = null,
    val dueDate: String? = null,
    val profileId: String? = null,
    val categoryColour: String? = null,
    val deepLink: String? = null,
    val payloadVersion: String? = null,
    /** task_reminder | summary | activity | other */
    val category: String? = null,
    /** reminders | summaries | activity */
    val channel: String? = null,
    val webUrl: String? = null,
    val settingsUrl: String? = null,
) {
    val isTaskReminder: Boolean get() = category == "task_reminder" || type == "reminder" || type == "snooze"

    companion object {
        fun from(d: Map<String, String>) = PushPayload(
            type = d["type"].orEmpty(),
            notificationId = d["notification_id"]?.ifBlank { null },
            title = d["title"].orEmpty().ifBlank { "When The F Is" },
            body = d["body"].orEmpty(),
            taskId = d["task_id"]?.ifBlank { null },
            dueDate = d["due_date"]?.ifBlank { null },
            profileId = d["profile_id"]?.ifBlank { null },
            categoryColour = d["category_colour"]?.ifBlank { null },
            deepLink = d["deep_link"]?.ifBlank { null },
            payloadVersion = d["payload_version"]?.ifBlank { null },
            category = d["category"]?.ifBlank { null },
            channel = d["channel"]?.ifBlank { null },
            webUrl = d["web_url"]?.ifBlank { null },
            settingsUrl = d["settings_url"]?.ifBlank { null },
        )
    }
}

@Singleton
class Notifier @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val store: uk.georgehall.whenthefis.core.SessionStore,
) {
    companion object {
        const val CH_REMINDERS = "reminders"
        const val CH_SUMMARIES = "summaries"
        /** Channel id used before 1.2.0; removed at startup. */
        private const val CH_SUMMARY_OLD = "summary"
        const val CH_ACTIVITY = "activity"
        const val CH_UPDATES = "updates"
        private const val UPDATE_NOTIF_ID = 0x5550
        const val ACTION_DONE = "uk.georgehall.whenthefis.DONE"
        const val ACTION_SNOOZE = "uk.georgehall.whenthefis.SNOOZE"
        const val EXTRA_TASK = "task_id"
        const val EXTRA_DATE = "due_date"
        const val EXTRA_PROFILE = "profile_id"
        const val EXTRA_NOTIF_ID = "notif_id"
        const val EXTRA_SERVER_NOTIF = "server_notification_id"

        /** The server names the channel; missing or unknown → reminders. */
        fun channelFor(name: String?): String = when (name) {
            CH_SUMMARIES, CH_ACTIVITY, CH_REMINDERS -> name
            else -> CH_REMINDERS
        }
    }

    fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_REMINDERS, ctx.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH).apply {
                description = ctx.getString(R.string.channel_reminders_desc); enableVibration(true); setSound(sound, attrs)
            },
            NotificationChannel(CH_SUMMARIES, ctx.getString(R.string.channel_summary), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = ctx.getString(R.string.channel_summary_desc)
            },
            NotificationChannel(CH_ACTIVITY, ctx.getString(R.string.channel_activity), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = ctx.getString(R.string.channel_activity_desc)
            },
            NotificationChannel(CH_UPDATES, ctx.getString(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = ctx.getString(R.string.channel_updates_desc)
            },
        ))
        runCatching { nm.deleteNotificationChannel(CH_SUMMARY_OLD) }
    }

    fun canPost(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Stable per-slot id so a snooze or repeat reminder replaces the earlier one. */
    private fun idFor(p: PushPayload): Int = (p.taskId?.let { "$it:${p.dueDate}:${p.profileId}" } ?: p.notificationId ?: p.title).hashCode()

    fun show(p: PushPayload) {
        if (!canPost()) return
        // Post to the channel the server names; anything missing or unknown goes to reminders.
        val channel = channelFor(p.channel)
        val nid = idFor(p)
        val appLink = p.deepLink?.takeIf { it.startsWith("whenthef://") }
            ?: p.taskId?.let { "whenthef://task/$it?date=${p.dueDate.orEmpty()}" }
        val web = p.webUrl ?: p.deepLink?.takeIf { it.startsWith("https://") }
        val open = if (appLink == null && web != null) {
            // Nothing the app can open: fall back to the website.
            Intent(Intent.ACTION_VIEW, Uri.parse(web)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else Intent(Intent.ACTION_VIEW, Uri.parse(appLink ?: "whenthef://today"), ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SERVER_NOTIF, p.notificationId)
        }
        val b = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_tick)
            .setContentTitle(p.title)
            .setContentText(p.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(p.body))
            .setAutoCancel(true)
            .setColor(colourFor(p.categoryColour).toArgb())
            .setContentIntent(PendingIntent.getActivity(ctx, nid, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setPriority(if (channel == CH_REMINDERS) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (channel == CH_REMINDERS) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_MESSAGE)

        if (p.isTaskReminder && p.taskId != null && p.dueDate != null) {
            // On the shared kitchen account a one-tap Done can't say who did it, so only per-person ("both")
            // reminders get Done there; for the rest, tapping the notification opens the task to tick it.
            if (!store.isKiosk || p.profileId != null) b.addAction(0, "Done", actionIntent(ACTION_DONE, p, nid))
            b.addAction(0, "Snooze 15m", actionIntent(ACTION_SNOOZE, p, nid))
        }
        NotificationManagerCompat.from(ctx).notify(nid, b.build())
    }

    private fun actionIntent(action: String, p: PushPayload, nid: Int): PendingIntent {
        val i = Intent(ctx, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TASK, p.taskId); putExtra(EXTRA_DATE, p.dueDate); putExtra(EXTRA_PROFILE, p.profileId)
            putExtra(EXTRA_NOTIF_ID, nid); putExtra(EXTRA_SERVER_NOTIF, p.notificationId)
        }
        return PendingIntent.getBroadcast(ctx, nid * 31 + action.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun cancel(nid: Int) = NotificationManagerCompat.from(ctx).cancel(nid)

    /** "Update available" — tapping opens the app's update prompt. */
    fun showUpdateAvailable(versionName: String, notes: String?, required: Boolean) {
        if (!canPost()) return
        val open = Intent(Intent.ACTION_VIEW, Uri.parse("whenthef://update"), ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val text = notes?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()?.removePrefix("- ") ?: "Tap to install the latest version."
        val b = NotificationCompat.Builder(ctx, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_tick)
            .setContentTitle(if (required) "Update needed: $versionName" else "Update available: $versionName")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notes?.takeIf { it.isNotBlank() } ?: text))
            .setColor(0xFF7C3AED.toInt())
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, UPDATE_NOTIF_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        NotificationManagerCompat.from(ctx).notify(UPDATE_NOTIF_ID, b.build())
    }

    fun showUpdated(versionName: String) {
        if (!canPost()) return
        NotificationManagerCompat.from(ctx).cancel(UPDATE_NOTIF_ID)
        val open = Intent(Intent.ACTION_VIEW, Uri.parse("whenthef://today"), ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
        NotificationManagerCompat.from(ctx).notify(UPDATE_NOTIF_ID, NotificationCompat.Builder(ctx, CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_tick)
            .setContentTitle("Updated to $versionName")
            .setContentText("When The F Is is up to date.")
            .setColor(0xFF7C3AED.toInt())
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, UPDATE_NOTIF_ID + 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build())
    }
}
