package uk.georgehall.whenthefis.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import uk.georgehall.whenthefis.BuildConfig
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class Session(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long?,
    val profileId: String,
    val displayName: String,
    val isAdmin: Boolean,
)

/** Tokens and device identity, kept in encrypted preferences. */
@Singleton
class SessionStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs: SharedPreferences = runCatching {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "wtf_session", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse { context.getSharedPreferences("wtf_session_plain", Context.MODE_PRIVATE) }

    private val _session = MutableStateFlow(read())
    val session: StateFlow<Session?> = _session.asStateFlow()
    val current: Session? get() = _session.value

    private fun read(): Session? {
        val access = prefs.getString("access", null) ?: return null
        return Session(
            accessToken = access,
            refreshToken = prefs.getString("refresh", "") ?: "",
            expiresAt = prefs.getLong("expires", 0L).takeIf { it > 0 },
            profileId = prefs.getString("profile_id", "") ?: "",
            displayName = prefs.getString("display_name", "") ?: "",
            isAdmin = prefs.getBoolean("is_admin", false),
        )
    }

    @Synchronized
    fun save(s: Session) {
        prefs.edit(commit = true) {
            putString("access", s.accessToken)
            putString("refresh", s.refreshToken)
            putLong("expires", s.expiresAt ?: 0L)
            putString("profile_id", s.profileId)
            putString("display_name", s.displayName)
            putBoolean("is_admin", s.isAdmin)
        }
        _session.value = s
    }

    @Synchronized
    fun clear() {
        prefs.edit(commit = true) {
            remove("access"); remove("refresh"); remove("expires")
            remove("profile_id"); remove("display_name"); remove("is_admin")
            remove("server_device_id"); remove("fcm_token_sent")
        }
        _session.value = null
    }

    /** Stable per-install id, sent as X-Device-Id until the server assigns its own device id. */
    val installId: String
        get() = prefs.getString("install_id", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("install_id", it) } }

    /** Id the server returned from POST /devices (what the API expects in X-Device-Id). */
    var serverDeviceId: String?
        get() = prefs.getString("server_device_id", null)
        set(v) = prefs.edit { if (v == null) remove("server_device_id") else putString("server_device_id", v) }

    val deviceIdHeader: String get() = serverDeviceId ?: installId

    var fcmTokenSent: String?
        get() = prefs.getString("fcm_token_sent", null)
        set(v) = prefs.edit { if (v == null) remove("fcm_token_sent") else putString("fcm_token_sent", v) }

    var baseUrl: String
        get() = prefs.getString("base_url", null) ?: BuildConfig.DEFAULT_BASE_URL
        set(v) = prefs.edit {
            val norm = v.trim().let { if (it.endsWith("/")) it else "$it/" }
            if (norm == BuildConfig.DEFAULT_BASE_URL) remove("base_url") else putString("base_url", norm)
        }

    var remindersEnabled: Boolean
        get() = prefs.getBoolean("reminders_enabled", true)
        set(v) = prefs.edit { putBoolean("reminders_enabled", v) }

    var ttsEnabled: Boolean
        get() = prefs.getBoolean("tts_enabled", false)
        set(v) = prefs.edit { putBoolean("tts_enabled", v) }

    // ---- Shared kitchen display ("Who did this?" when ticking) ----
    private val _kiosk by lazy { kotlinx.coroutines.flow.MutableStateFlow(kioskAccount || kioskOverride) }
    /** True on a shared account (in_household = false) or when "Shared kitchen display" is switched on. */
    val kiosk: kotlinx.coroutines.flow.StateFlow<Boolean> get() = _kiosk
    val isKiosk: Boolean get() = kioskAccount || kioskOverride
    var kioskAccount: Boolean
        get() = prefs.getBoolean("kiosk_account", false)
        set(v) { prefs.edit { putBoolean("kiosk_account", v) }; _kiosk.value = v || kioskOverride }
    var kioskOverride: Boolean
        get() = prefs.getBoolean("kiosk_override", false)
        set(v) { prefs.edit { putBoolean("kiosk_override", v) }; _kiosk.value = kioskAccount || v }

    // ---- App updates ----
    var autoUpdateCheck: Boolean
        get() = prefs.getBoolean("update_auto_check", true)
        set(v) = prefs.edit { putBoolean("update_auto_check", v) }
    var autoUpdateDownload: Boolean
        get() = prefs.getBoolean("update_auto_download", true)
        set(v) = prefs.edit { putBoolean("update_auto_download", v) }
    var lastUpdateCheck: Long
        get() = prefs.getLong("update_last_check", 0L)
        set(v) = prefs.edit { putLong("update_last_check", v) }
    var dismissedUpdateCode: Int
        get() = prefs.getInt("update_dismissed_code", 0)
        set(v) = prefs.edit { putInt("update_dismissed_code", v) }
    var notifiedUpdateCode: Int
        get() = prefs.getInt("update_notified_code", 0)
        set(v) = prefs.edit { putInt("update_notified_code", v) }

    // ---- Kitchen display preferences ----
    var kitchenSize: Int
        get() = prefs.getInt("kitchen_size", 2)
        set(v) = prefs.edit { putInt("kitchen_size", v) }
    var kitchenShowDone: Boolean
        get() = prefs.getBoolean("kitchen_show_done", false)
        set(v) = prefs.edit { putBoolean("kitchen_show_done", v) }
    var kitchenShowOverdue: Boolean
        get() = prefs.getBoolean("kitchen_show_overdue", true)
        set(v) = prefs.edit { putBoolean("kitchen_show_overdue", v) }
    var kitchenKeepAwake: Boolean
        get() = prefs.getBoolean("kitchen_keep_awake", true)
        set(v) = prefs.edit { putBoolean("kitchen_keep_awake", v) }

    // ---- Look and sound ----
    var themeId: String
        get() = prefs.getString("theme_id", "android14") ?: "android14"
        set(v) = prefs.edit { putString("theme_id", v) }
    var chimeEnabled: Boolean
        get() = prefs.getBoolean("chime_enabled", true)
        set(v) = prefs.edit { putBoolean("chime_enabled", v) }

    // ---- Kitchen screensaver ----
    /** Minutes without a touch before the kitchen display's screensaver starts; 0 = never. */
    /** Kitchen display: how far ahead to show (KitchenAhead ordinal: today, this week, this month, this year). */
    /** Screensaver calendar: on/off, panel opacity (0.1–0.9), month grid or upcoming list, and whether upcoming lists jobs too. */
    var saverCalendar: Boolean
        get() = prefs.getBoolean("saver_calendar", true)
        set(v) = prefs.edit { putBoolean("saver_calendar", v) }
    var saverCalendarOpacity: Float
        get() = prefs.getFloat("saver_calendar_opacity", 0.45f)
        set(v) = prefs.edit { putFloat("saver_calendar_opacity", v) }
    var saverCalendarMonth: Boolean
        get() = prefs.getBoolean("saver_calendar_month", false)
        set(v) = prefs.edit { putBoolean("saver_calendar_month", v) }
    var saverCalendarTasks: Boolean
        get() = prefs.getBoolean("saver_calendar_tasks", false)
        set(v) = prefs.edit { putBoolean("saver_calendar_tasks", v) }

    var kitchenAhead: Int
        get() = prefs.getInt("kitchen_ahead", 0)
        set(v) = prefs.edit { putInt("kitchen_ahead", v) }

    /** When this phone last told the server its push token: re-sent daily so a lost registration heals itself. */
    var lastDeviceRegisterAt: Long
        get() = prefs.getLong("last_device_register_at", 0L)
        set(v) = prefs.edit { putLong("last_device_register_at", v) }

    var askedNotificationPermission: Boolean
        get() = prefs.getBoolean("asked_notification_permission", false)
        set(v) = prefs.edit { putBoolean("asked_notification_permission", v) }

    /** Timed reminders as Live Updates (Samsung Now Bar, status-bar chip) on Android 16+. */
    /** The server supports "keep reminding until done" (GET /config features.reminder_repeat). */
    /** The server's feature flags from GET /config, as JSON. */
    var featuresJson: String?
        get() = prefs.getString("server_features", null)
        set(v) = prefs.edit { putString("server_features", v) }

    /** A server feature flag; [default] when the server didn't say (an older server). */
    fun feature(name: String, default: Boolean): Boolean {
        return featureFlag(featuresJson, name, default)
    }

    /** Categories on this server (1.10.0 switches them off). */
    val categoriesOn: Boolean get() = feature("categories", true)
    /** Whether "Both" may be offered (1.10.0: no). */
    val bothOn: Boolean get() = feature("both_assignee", true) && prefs.getBoolean("allow_both", true)
    var allowBoth: Boolean
        get() = prefs.getBoolean("allow_both", true)
        set(v) = prefs.edit { putBoolean("allow_both", v) }

    var lastCheckDay: String?
        get() = prefs.getString("last_check_day", null)
        set(v) = prefs.edit { putString("last_check_day", v) }

    /** Last GET /sync stamp; a different one means something changed. */
    var syncStamp: String?
        get() = prefs.getString("sync_stamp", null)
        set(v) = prefs.edit { putString("sync_stamp", v) }

    var serverRepeatReminders: Boolean
        get() = prefs.getBoolean("server_repeat_reminders", false)
        set(v) = prefs.edit { putBoolean("server_repeat_reminders", v) }

    /** Pin "what's next" as an ongoing notification (Now Bar / lock screen). On by default on Android 16+. */
    var nowBarPinned: Boolean
        get() = prefs.getBoolean("now_bar_pinned", android.os.Build.VERSION.SDK_INT >= 36)
        set(v) = prefs.edit { putBoolean("now_bar_pinned", v) }

    var liveUpdates: Boolean
        get() = prefs.getBoolean("live_updates", true)
        set(v) = prefs.edit { putBoolean("live_updates", v) }

    var screensaverMinutes: Int
        get() = prefs.getInt("screensaver_minutes", 15)
        set(v) = prefs.edit { putInt("screensaver_minutes", v) }

    /** Default text size for widgets (0 Small … 3 Extra large); each widget's "Aa" button can override it. */
    var widgetTextSize: Int
        get() = prefs.getInt("widget_text_size", 1)
        set(v) = prefs.edit { putInt("widget_text_size", v) }

    var widgetPerson: String
        get() = prefs.getString("widget_person", "me") ?: "me"
        set(v) = prefs.edit { putString("widget_person", v) }
}
