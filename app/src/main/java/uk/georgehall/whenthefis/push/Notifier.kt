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
import uk.georgehall.whenthefis.core.UkTime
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
    /** HH:MM, from the push if the server sends it, otherwise looked up in the cache. */
    val dueTime: String? = null,
    /** Seconds until the notification removes itself (repeat nudges send 3600). */
    val expiresIn: Long? = null,
    /** True for a "keep reminding" nudge after the first reminder. */
    val repeat: Boolean = false,
    /** Stable key: a new message with the same tag replaces the old one (e.g. "digest:{profile_id}"). */
    val tag: String? = null,
    /** Bullet lines for a list notification (the to-do digest); shown one per line, expandable. */
    val lines: List<String> = emptyList(),
    /** Digest lines with the job they're about, so a line can be taken off as soon as the job is ticked. */
    val items: List<DigestItem> = emptyList(),
    /** Digest: how many jobs there were before the server's line cap. */
    val total: Int? = null,
    /** Digest: the server says everything's done today. */
    val allDone: Boolean = false,
) {
    val isDigest: Boolean get() = type == "digest"

    val isTaskReminder: Boolean get() = category == "task_reminder" || type == "reminder" || type == "snooze" || type == "reminder_repeat"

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
            dueTime = d["due_time"]?.ifBlank { null }?.take(5),
            expiresIn = d["expires_in"]?.toLongOrNull()
                ?: d["expires_at"]?.let { runCatching { (java.time.Instant.parse(it).toEpochMilli() - System.currentTimeMillis()) / 1000 }.getOrNull() },
            repeat = d["repeat"] == "true" || d["type"] == "reminder_repeat",
            tag = d["tag"]?.ifBlank { null },
            total = d["total"]?.toIntOrNull(),
            allDone = d["all_done"] == "true",
            items = d["items"]?.let { raw ->
                runCatching {
                    (kotlinx.serialization.json.Json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonArray).mapNotNull { e ->
                        val o = e as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                        fun f(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it != "null" && it.isNotBlank() }
                        f("text")?.let { DigestItem(f("task_id"), f("due_date"), it) }
                    }
                }.getOrNull()
            }.orEmpty(),
            lines = d["lines"]?.let { raw ->
                // A JSON array of strings, or newline-separated text.
                runCatching { kotlinx.serialization.json.Json.parseToJsonElement(raw).let { it as kotlinx.serialization.json.JsonArray }.map { (it as kotlinx.serialization.json.JsonPrimitive).content } }
                    .getOrElse { raw.split('\n') }
            }.orEmpty().map { it.trim().removePrefix("•").removePrefix("*").removePrefix("-").trim() }.filter { it.isNotEmpty() },
        )
    }
}

/** One line of the to-do digest and the job it's about. */
data class DigestItem(val taskId: String?, val dueDate: String?, val text: String)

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
    private fun idFor(p: PushPayload): Int = (p.tag ?: p.taskId?.let { "$it:${p.dueDate}:${p.profileId}" } ?: p.notificationId ?: p.title).hashCode()

    fun show(p0: PushPayload, silent: Boolean = false) {
        if (!canPost()) return
        if (p0.isDigest) {
            // Never on the kitchen/display account; one per person, replaced in place.
            if (!store.isKiosk) showDigest(DigestState.from(p0).also(::saveDigest), p0, silent)
            return
        }
        // Items carry the lines when the server sends them.
        val p = if (p0.items.isNotEmpty() && p0.lines.isEmpty()) p0.copy(lines = p0.items.map { it.text }) else p0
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
            .setContentText(p.body.ifBlank { p.lines.take(3).joinToString(" · ") })
            .setStyle(
                if (p.lines.isNotEmpty()) NotificationCompat.InboxStyle().also { st ->
                    if (p.body.isNotBlank()) st.setBigContentTitle(p.title)
                    p.lines.take(12).forEach { st.addLine("• $it") }
                    if (p.lines.size > 12) st.setSummaryText("+${p.lines.size - 12} more")
                } else NotificationCompat.BigTextStyle().bigText(p.body),
            )
            .setAutoCancel(true)
            .setColor(colourFor(p.categoryColour).toArgb())
            .setContentIntent(PendingIntent.getActivity(ctx, nid, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setPriority(if (channel == CH_REMINDERS) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (channel == CH_REMINDERS) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_MESSAGE)

        liveUpdate(b, p)
        // Repeat nudges (and anything the server gives an expiry) remove themselves, an hour by default for nudges.
        val expiresMs = p.expiresIn?.times(1000) ?: if (p.repeat) 60 * 60_000L else null
        if (expiresMs != null && expiresMs > 0) b.setTimeoutAfter(expiresMs)
        if (p.repeat) b.setOnlyAlertOnce(false).setSubText("Still to do")

        if (p.isTaskReminder && p.taskId != null && p.dueDate != null) {
            // On the shared kitchen account a one-tap Done can't say who did it, so only per-person ("both")
            // reminders get Done there; for the rest, tapping the notification opens the task to tick it.
            if (!store.isKiosk || p.profileId != null) b.addAction(0, "Done", actionIntent(ACTION_DONE, p, nid))
            b.addAction(0, "Snooze 15m", actionIntent(ACTION_SNOOZE, p, nid))
        }
        if (silent) b.setSilent(true).setOnlyAlertOnce(true)
        NotificationManagerCompat.from(ctx).notify(nid, b.build())
    }

    // ---- To-do digest: keep the one on screen honest as jobs get ticked ----

    private val digestPrefs by lazy { ctx.getSharedPreferences("digest", Context.MODE_PRIVATE) }

    private fun saveDigest(d: DigestState) {
        val j = kotlinx.serialization.json.buildJsonObject {
            fun put(k: String, v: String) = put(k, kotlinx.serialization.json.JsonPrimitive(v))
            put("tag", d.tag); put("title", d.title); put("body", d.body)
            put("more", kotlinx.serialization.json.JsonPrimitive(d.more)); put("expires_at", kotlinx.serialization.json.JsonPrimitive(d.expiresAt))
            put("all_done", kotlinx.serialization.json.JsonPrimitive(d.allDone))
            put("items", kotlinx.serialization.json.JsonArray(d.items.map { i ->
                kotlinx.serialization.json.buildJsonObject {
                    put("text", kotlinx.serialization.json.JsonPrimitive(i.text))
                    i.taskId?.let { put("task_id", kotlinx.serialization.json.JsonPrimitive(it)) }
                    i.dueDate?.let { put("due_date", kotlinx.serialization.json.JsonPrimitive(it)) }
                }
            }))
        }
        digestPrefs.edit().putString("state", j.toString()).remove("last").apply()
    }

    private fun loadDigest(): DigestState? {
        val o = digestPrefs.getString("state", null)?.let { runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it) as kotlinx.serialization.json.JsonObject }.getOrNull() } ?: return null
        fun str(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
        val items = PushPayload.from(mapOf("items" to (o["items"]?.toString() ?: "[]"))).items
        return DigestState(str("tag") ?: return null, str("title").orEmpty(), str("body").orEmpty(), items, str("more")?.toIntOrNull() ?: 0, str("expires_at")?.toLongOrNull() ?: 0L, str("all_done") == "true")
    }

    private fun showDigest(d: DigestState, p: PushPayload?, silent: Boolean) {
        val left = d.expiresAt - System.currentTimeMillis()
        if (left <= 0) return
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(p?.deepLink?.takeIf { it.startsWith("whenthef://") } ?: "whenthef://today"), ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SERVER_NOTIF, p?.notificationId)
        }
        val b = NotificationCompat.Builder(ctx, CH_SUMMARIES)
            .setSmallIcon(R.drawable.ic_stat_tick)
            .setContentTitle(d.title)
            .setContentText(if (d.allDone) d.body else d.items.take(3).joinToString(" · ") { it.text }.ifBlank { d.body })
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, d.tag.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setTimeoutAfter(left)
            // A new digest alerts (it replaces the last one); taking a line off re-posts quietly.
            .setOnlyAlertOnce(false)
        if (d.allDone) b.setStyle(NotificationCompat.BigTextStyle().bigText(d.body))
        else b.setStyle(NotificationCompat.InboxStyle().also { st ->
            st.setBigContentTitle(d.title)
            d.lines.forEach { st.addLine(it) }
            if (d.more > 0) st.setSummaryText("+${d.more} more")
        })
        if (silent) b.setSilent(true).setOnlyAlertOnce(true)
        NotificationManagerCompat.from(ctx).notify(d.tag, 0, b.build())
    }

    /**
     * Takes ticked jobs off the digest that's showing ([doneKeys] are "taskId:dueDate"). Silent; when nothing's
     * left it becomes "All done" for ten minutes.
     */
    fun pruneDigest(doneKeys: Set<String>, openKeys: Set<String>? = null, today: String? = null) {
        val d = loadDigest() ?: return
        if (System.currentTimeMillis() >= d.expiresAt) { digestPrefs.edit().remove("state").apply(); return }
        val next = d.without(doneKeys, openKeys, today) ?: return
        saveDigest(next)
        showDigest(next, null, silent = true)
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

    /** Clears a reminder (and its Now Bar Live Update) once the job is ticked anywhere. */
    fun cancelFor(taskId: String, dueDate: String, profileId: String?) =
        cancel(idFor(PushPayload(type = "reminder", title = "", body = "", taskId = taskId, dueDate = dueDate, profileId = profileId)))

    /**
     * Android 16 Live Updates, which Samsung's One UI 8 shows in the Now Bar and status bar (and Pixels show as a
     * status-bar chip): a timed reminder becomes a pinned notification with a live countdown to the due time, a
     * short chip ("in 15m") and Done / Snooze, until it's ticked, snoozed, or an hour past due. Older phones just
     * get the normal reminder. Uses the documented extras directly, so it works without newer build tools.
     */
    private fun liveUpdate(b: NotificationCompat.Builder, p: PushPayload) {
        if (!store.liveUpdates || !p.isTaskReminder || p.taskId == null || p.dueDate == null) return
        val time = UkTime.parseTime(p.dueTime) ?: return
        val due = java.time.LocalDate.parse(p.dueDate).atTime(time).atZone(UkTime.ZONE).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        if (due < now - 60 * 60_000L || due > now + 12 * 3_600_000L) return // only for something close at hand
        b.setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setWhen(due).setShowWhen(true)
            .setUsesChronometer(due > now).setChronometerCountDown(due > now)
            .setTimeoutAfter((due + 60 * 60_000L - now).coerceAtLeast(15 * 60_000L))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
        val mins = ((due - now) / 60_000L).toInt()
        val chip = when {
            mins <= 0 -> "Now"
            mins < 60 -> "${mins}m"
            else -> "%d:%02d".format(time.hour, time.minute)
        }
        b.addExtras(android.os.Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true) // Notification.EXTRA_REQUEST_PROMOTED_ONGOING
            putString("android.shortCriticalText", chip) // Notification.EXTRA_SHORT_CRITICAL_TEXT
        })
    }

    /** Whether Android lets this app post Live Updates (Android 16+); null on older phones where it doesn't apply. */
    fun canPostLiveUpdates(): Boolean? {
        if (Build.VERSION.SDK_INT < 36) return null
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java) ?: return null
        return runCatching { nm.javaClass.getMethod("canPostPromotedNotifications").invoke(nm) as Boolean }.getOrNull()
    }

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
