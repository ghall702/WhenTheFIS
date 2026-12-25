package uk.georgehall.whenthefis.push

import android.app.ActivityManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import androidx.core.content.PackageManagerCompat
import androidx.core.content.UnusedAppRestrictionsConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Phone makers that stop background apps in their own ways. Each needs its own steps. */
enum class Brand { Samsung, Honor, Pixel, Other;
    companion object {
        fun current(): Brand {
            val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
            return when {
                "samsung" in m -> Samsung
                "honor" in m || "huawei" in m -> Honor
                "google" in m -> Pixel
                else -> Other
            }
        }
    }
}

/** One thing that can stop notifications arriving, whether it's fine, and how to fix it. */
data class HealthCheck(
    val id: String,
    val title: String,
    val body: String,
    /** null = we can't tell from inside the app (the person has to check), true = fine, false = needs fixing. */
    val ok: Boolean?,
    val action: String? = null,
)

/**
 * Works out what could be stopping reminders on this phone: Android's own switches first (permission, the
 * Reminders channel, battery optimisation, background restriction, standby bucket, hibernation), then the
 * extra layer each maker adds: Samsung's sleeping apps, Honor's App launch manager, Pixel's adaptive battery.
 */
@Singleton
class PushHealth @Inject constructor(@ApplicationContext private val ctx: Context, private val tokens: PushTokens, private val notifier: Notifier) {
    val brand = Brand.current()

    suspend fun checks(): List<HealthCheck> = withContext(Dispatchers.IO) {
        val nm = NotificationManagerCompat.from(ctx)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val am = ctx.getSystemService(ActivityManager::class.java)
        val list = mutableListOf<HealthCheck>()

        list += HealthCheck("push", "Push is built in", "This copy of the app can receive messages from the server.", tokens.available)
        list += HealthCheck("permission", "Notifications allowed", "Android has to let the app show notifications.", nm.areNotificationsEnabled(), "Allow")
        val reminders = if (Build.VERSION.SDK_INT >= 26) ctx.getSystemService(NotificationManager::class.java)?.getNotificationChannel(Notifier.CH_REMINDERS) else null
        list += HealthCheck(
            "channel", "Reminders pop up", "The Reminders category should be on, with pop-up on screen.",
            reminders?.let { it.importance >= NotificationManager.IMPORTANCE_HIGH } ?: true, "Open",
        )
        list += HealthCheck(
            "battery", "Battery: Unrestricted", "Lets reminders through even when the phone has been idle for a while.",
            pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true, "Allow",
        )
        if (Build.VERSION.SDK_INT >= 28) {
            list += HealthCheck("background", "Background use allowed", "Background use for this app hasn't been turned off.", am?.isBackgroundRestricted != true, "Open")
            val bucket = ctx.getSystemService(UsageStatsManager::class.java)?.appStandbyBucket
            if (bucket != null) list += HealthCheck(
                "bucket", "Not held back for low use", "Android delays messages to apps it thinks you rarely use.",
                bucket <= UsageStatsManager.STANDBY_BUCKET_FREQUENT, null,
            )
        }
        val hibernation = runCatching { PackageManagerCompat.getUnusedAppRestrictionsStatus(ctx).get(3, TimeUnit.SECONDS) }.getOrNull()
        if (hibernation != null && hibernation != UnusedAppRestrictionsConstants.FEATURE_NOT_AVAILABLE && hibernation != UnusedAppRestrictionsConstants.ERROR) {
            list += HealthCheck(
                "hibernate", "Won't be paused if unused", "Turn off “Pause app activity if unused”, so Android never resets the app.",
                hibernation == UnusedAppRestrictionsConstants.DISABLED, "Open",
            )
        }
        notifier.canPostLiveUpdates()?.let { allowed ->
            list += HealthCheck(
                "live", if (brand == Brand.Samsung) "Reminders in the Now Bar" else "Reminders as Live Updates",
                "Lets a reminder that's coming up sit on the lock screen with a countdown until it's done.", allowed, "Allow",
            )
        }
        when (brand) {
            Brand.Samsung -> list += HealthCheck(
                "samsung", "Samsung: Never sleeping apps",
                "Samsung puts apps it thinks are idle to sleep, and then their messages wait. Add When The F Is to Never sleeping apps (Battery → Background usage limits).",
                null, "Open",
            ).also {
                list += HealthCheck(
                    "brief", "Samsung: Brief pop-ups",
                    "For the small pill-shaped pop-up at the top of the screen: open Reminders, set Alert, then under Pop-up style choose Brief. Do the same for Household activity if you like. (Settings → Notifications → Notification pop-up style lists the apps set to Brief.)",
                    null, "Open",
                )
            }
            Brand.Honor -> list += HealthCheck(
                "honor", "Honor: App launch, managed by you",
                "Honor stops apps from running in the background unless you say otherwise. In App launch, turn off Manage automatically for When The F Is, then turn on Auto-launch, Secondary launch and Run in background. Also keep Power saving mode off.",
                null, "Open",
            )
            Brand.Pixel -> list += HealthCheck(
                "pixel", "Pixel: Adaptive Battery",
                "Pixels hold back apps you open less often. Setting battery to Unrestricted (above) stops that; also check Do Not Disturb lets Reminders through if you use it.",
                null, null,
            )
            Brand.Other -> {}
        }
        list
    }

    /** Opens the settings page for a check, trying the maker's own screen first and falling back to Android's. */
    fun open(id: String) {
        val pkg = ctx.packageName
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        val tries: List<Intent> = when (id) {
            "permission" -> listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg), appDetails)
            "channel", "brief" -> listOf(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg).putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CH_REMINDERS),
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
            )
            // Sideloaded app, so asking directly is fine; the list page is the fallback.
            "battery" -> listOf(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg")),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appDetails,
            )
            "live" -> listOf(
                Intent("android.settings.MANAGE_APP_PROMOTED_NOTIFICATIONS").putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
            )
            "hibernate" -> listOf(IntentCompat.createManageUnusedAppRestrictionsIntent(ctx, pkg), appDetails)
            "samsung" -> listOf(
                // Samsung's documented deep link: activity_type 2 = "Never sleeping apps".
                Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY").setPackage("com.samsung.android.lool").putExtra("activity_type", 2),
                Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")),
                appDetails,
            )
            "honor" -> listOf(
                Intent().setComponent(ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
                Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
                Intent().setComponent(ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.optimize.process.ProtectActivity")),
                appDetails,
            )
            else -> listOf(appDetails)
        }
        for (i in tries) {
            val ok = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return
        }
    }
}
