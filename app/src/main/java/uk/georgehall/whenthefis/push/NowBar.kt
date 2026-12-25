package uk.georgehall.whenthefis.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.MainActivity
import uk.georgehall.whenthefis.R
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.domain.Slot
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "What's next", pinned: one quiet ongoing notification that always shows the next thing to do (missed jobs
 * first, then today's by time). On Android 16 it's a Live Update, so Samsung's One UI 8 shows it in the Now Bar
 * on the lock screen, with a countdown to the due time and a Done button. Gone only when there's nothing left
 * or it's switched off.
 *
 * Kept up without anyone having to open the app: redrawn when the board changes (every widget refresh), when the
 * app opens or comes back, on every sync check (each minute on screen, every 15 minutes in the background), after
 * a restart or an app update, straight after it's swiped away, and by an alarm at the next moment it should
 * change (the due time, an hour after it, and at least every 30 minutes).
 */
@Singleton
class NowBar @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val store: SessionStore,
    private val hub: uk.georgehall.whenthefis.data.repo.HubRepository,
    private val notifier: Notifier,
) {
    companion object {
        /** Default importance (silenced) rather than low: Android only promotes Live Updates from visible channels. */
        const val CH_NOW = "now_live"
        private const val CH_NOW_OLD = "now"
        const val NOW_ID = 7_340_001
    }

    private fun channel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        runCatching { nm.deleteNotificationChannel(CH_NOW_OLD) }
        nm.createNotificationChannel(
            NotificationChannel(CH_NOW, "What's next (Now Bar)", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Always shows the next thing to do, in the Now Bar and on the lock screen. Silent."
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
    }

    private val mutex = kotlinx.coroutines.sync.Mutex()
    /** What's on screen now, so an unchanged card isn't re-posted (and doesn't flicker the Now Bar). */
    @Volatile private var lastSignature: String? = null

    suspend fun refresh(force: Boolean = false) = mutex.withLock {
        if (force) lastSignature = null
        refreshLocked()
    }

    private fun cancelAll(nm: NotificationManagerCompat) {
        nm.cancel(NOW_ID); lastSignature = null
        NowBarReceiver.cancelTick(ctx)
    }

    private fun isShowing(): Boolean = runCatching {
        ctx.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == NOW_ID }
    }.getOrDefault(false)

    private suspend fun refreshLocked() {
        val me = store.current?.profileId
        val nm = NotificationManagerCompat.from(ctx)
        if (me != null) runCatching {
            // Keep the to-do digest on screen in step: ticked jobs come off it straight away.
            val b = hub.observeBoard(UkTime.todayIso()).first()
            val all = b.today + b.overdue
            val done = all.filter { it.completed }
            // Jobs no longer listed at all were ticked (missed ones drop off) or removed; only trust that when the
            // board actually has something in it.
            val open = all.filter { !it.completed }.map { "${it.taskId}:${it.dueDate}" }.toSet().takeIf { all.isNotEmpty() }
            notifier.pruneDigest(done.map { "${it.taskId}:${it.dueDate}" }.toSet(), open, UkTime.todayIso())
            // A reminder still showing for something now ticked (here, on another phone or the website) goes.
            done.forEach { notifier.cancelFor(it.taskId, it.dueDate, it.profileIdForApi) }
        }
        if (!store.nowBarPinned || me == null || store.isKiosk || !nm.areNotificationsEnabled()) { cancelAll(nm); return }
        val today = UkTime.todayIso()
        val board = hub.observeBoard(today).first()
        fun mineOnly(l: List<Slot>) = l.filter { !it.completed && !it.isGoodStuff && (it.ownerId == null || it.ownerId == me || it.column == "shared") }
            .distinctBy { it.taskId + it.dueDate }
        val nowMin = UkTime.now().let { it.hour * 60 + it.minute }
        fun mins(s: Slot) = UkTime.parseTime(s.dueTime)?.let { it.hour * 60 + it.minute }
        val missed = mineOnly(board.overdue).sortedBy { it.dueDate }
        val todays = mineOnly(board.today).filter { it !in missed }
            .sortedWith(compareBy<Slot> { mins(it) ?: Int.MAX_VALUE })
        // Next: anything missed, then the next timed job still ahead (or just gone), then untimed ones.
        val next = missed.firstOrNull()
            ?: todays.firstOrNull { (mins(it) ?: Int.MAX_VALUE) >= nowMin - 60 }
            ?: todays.firstOrNull()
        if (next == null) { cancelAll(nm); return }
        val left = (missed.size + todays.size - 1).coerceAtLeast(0)
        post(next, isMissed = next in missed, left = left)
    }

    private fun post(s: Slot, isMissed: Boolean, left: Int) {
        channel()
        val time = UkTime.parseTime(s.dueTime)
        val due = if (!isMissed && time != null) LocalDate.parse(s.dueDate).atTime(time).atZone(UkTime.ZONE).toInstant().toEpochMilli() else null
        val now = System.currentTimeMillis()
        val text = buildString {
            when {
                isMissed -> append("Missed · ").append(runCatching { UkTime.shortDate(UkTime.parse(s.dueDate)) }.getOrDefault(s.dueDate))
                time != null -> append("Due ").append(s.dueTime!!.take(5))
                else -> append("Today")
            }
            if (left > 0) append(" · ").append(left).append(" more")
        }
        val open = Intent(Intent.ACTION_VIEW, Uri.parse("whenthef://task/${s.taskId}?date=${s.dueDate}"), ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val b = NotificationCompat.Builder(ctx, CH_NOW)
            .setSmallIcon(R.drawable.ic_stat_tick)
            .setContentTitle(s.title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(due != null)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(PendingIntent.getActivity(ctx, NOW_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        if (due != null) b.setWhen(due).setUsesChronometer(due > now).setChronometerCountDown(due > now)
        if (s.kind != "appointment") {
            val done = Intent(ctx, NotificationActionReceiver::class.java).apply {
                action = Notifier.ACTION_DONE
                putExtra(Notifier.EXTRA_TASK, s.taskId); putExtra(Notifier.EXTRA_DATE, s.dueDate); putExtra(Notifier.EXTRA_PROFILE, s.profileIdForApi)
                putExtra(Notifier.EXTRA_NOTIF_ID, NOW_ID)
            }
            b.addAction(0, "Done", PendingIntent.getBroadcast(ctx, NOW_ID, done, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        val chip = when {
            isMissed -> "Missed"
            due == null -> "To do"
            due <= now -> "Now"
            due - now < 3_600_000 -> "${(due - now) / 60_000}m"
            else -> s.dueTime!!.take(5)
        }
        if (store.liveUpdates) b.setRequestPromotedOngoing(true) // Live Update → Now Bar
        b.setShortCriticalText(chip)
        // Swiped away (Android 14+ allows that even for pinned cards): put it straight back. Settings turns it off.
        b.setDeleteIntent(NowBarReceiver.pending(ctx, NowBarReceiver.ACTION_DISMISSED))
        // Next moment the card should change by itself: due time ("Now"), an hour later (it moves on), or 30 min.
        val ticks = listOfNotNull(due?.takeIf { it > now }, due?.plus(61 * 60_000L)?.takeIf { it > now }, now + 30 * 60_000L)
        NowBarReceiver.scheduleTick(ctx, ticks.min())
        val sig = listOf(s.key, s.title, text, chip, due, store.liveUpdates, left).joinToString("|")
        if (sig == lastSignature && isShowing()) return
        runCatching { NotificationManagerCompat.from(ctx).notify(NOW_ID, b.build()) }.onSuccess { lastSignature = sig }
    }
}


/**
 * Brings "What's next" back by itself: after a restart or an app update, straight after it's swiped away, and at
 * the alarm set for the next moment it should change. No exact-alarm permission needed (inexact, allowed in Doze).
 */
@dagger.hilt.android.AndroidEntryPoint
class NowBarReceiver : android.content.BroadcastReceiver() {
    @Inject lateinit var nowBar: NowBar

    companion object {
        const val ACTION_DISMISSED = "uk.georgehall.whenthefis.NOWBAR_DISMISSED"
        const val ACTION_TICK = "uk.georgehall.whenthefis.NOWBAR_TICK"

        fun pending(ctx: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(ctx, action.hashCode(), Intent(ctx, NowBarReceiver::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        fun scheduleTick(ctx: Context, at: Long) {
            val am = ctx.getSystemService(android.app.AlarmManager::class.java) ?: return
            runCatching { am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pending(ctx, ACTION_TICK)) }
        }

        fun cancelTick(ctx: Context) {
            runCatching { ctx.getSystemService(android.app.AlarmManager::class.java)?.cancel(pending(ctx, ACTION_TICK)) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                // A swipe-away needs a fresh post even though nothing changed.
                runCatching { nowBar.refresh(force = true) }
            } finally { pending.finish() }
        }
    }
}
