package uk.georgehall.whenthefis.ui

import uk.georgehall.whenthefis.core.UkTime

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.BuildConfig
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.remote.AuthEvents
import uk.georgehall.whenthefis.data.repo.AccountRepository
import uk.georgehall.whenthefis.data.repo.AuthRepository
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.push.PushTokens
import uk.georgehall.whenthefis.sync.SyncScheduler
import uk.georgehall.whenthefis.update.AppUpdater
import uk.georgehall.whenthefis.update.UpdateManifest
import uk.georgehall.whenthefis.update.UpdateState
import javax.inject.Inject

/** Where a deep link (whenthef://task/{id}?date=...) should take the user. */
sealed interface Link {
    data class Task(val id: String, val date: String?) : Link
    data object Today : Link
    data object Notifications : Link
    data object NewTask : Link
}

@HiltViewModel
class AppViewModel @Inject constructor(
    private val store: SessionStore,
    private val auth: AuthRepository,
    private val hub: HubRepository,
    private val account: AccountRepository,
    private val sync: SyncScheduler,
    private val tokens: PushTokens,
    @dagger.hilt.android.qualifiers.ApplicationContext private val tokensContext: android.content.Context,
    val updater: AppUpdater,
    private val goodStuff: uk.georgehall.whenthefis.data.repo.GoodStuffRepository,
    events: AuthEvents,
) : ViewModel() {
    val signedIn: StateFlow<Boolean> = store.session.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, store.current != null)

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _link = MutableStateFlow<Link?>(null)
    val link: StateFlow<Link?> = _link.asStateFlow()

    private val _updateRequired = MutableStateFlow(false)
    val updateRequired: StateFlow<Boolean> = _updateRequired.asStateFlow()

    private val _sessionExpired = MutableStateFlow(false)
    val sessionExpired: StateFlow<Boolean> = _sessionExpired.asStateFlow()

    private var lastForegroundSync = 0L

    val goodStuffOn: StateFlow<Boolean> = goodStuff.capabilities.map { it?.features?.goodStuff == true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch {
            // Show cached data straight away; never block the splash on the network.
            _ready.value = true
            auth.config().onSuccess { c ->
                store.serverRepeatReminders = (c.features?.get("reminder_repeat") as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
                store.featuresJson = c.features?.toString()
                store.allowBoth = c.assignees?.allowBoth ?: true
                UkTime.syncWith(c.serverTime)
                uk.georgehall.whenthefis.core.ServerFlags.load(store)
                _updateRequired.value = c.minAndroidVersion > BuildConfig.VERSION_CODE
                // The server says this version is too old: look for the new APK straight away.
                if (_updateRequired.value) { updater.undismiss(); updater.check() }
            }
        }
        viewModelScope.launch { events.events.collect { _sessionExpired.value = true; hub.wipe() } }
        if (store.current != null) viewModelScope.launch { goodStuff.loadCapabilities() }
    }

    val updateState: StateFlow<UpdateState> = updater.state

    fun onForeground() {
        viewModelScope.launch {
            // Back from Android's "Install unknown apps" page? Carry on with the update.
            updater.resumeAfterPermission()
            if (store.autoUpdateCheck) updater.checkIfDue()
        }
        if (store.current == null) return
        val now = System.currentTimeMillis()
        if (now - lastForegroundSync < 60_000) return
        lastForegroundSync = now
        viewModelScope.launch { hub.bootstrap() }
        viewModelScope.launch { goodStuff.loadCapabilities(); goodStuff.notifyChanged() }
        // Every app open: tell the server this device's token again (every account, kitchen included).
        ensurePushRegistered(force = true)
    }

    fun onSignedIn() {
        _sessionExpired.value = false
        lastForegroundSync = System.currentTimeMillis()
        sync.schedulePeriodic()
        viewModelScope.launch { hub.bootstrap() }
        viewModelScope.launch { goodStuff.loadCapabilities() }
        ensurePushRegistered(force = true)
    }

    private fun ensurePushRegistered(force: Boolean = false) {
        if (!tokens.available) return
        viewModelScope.launch {
            val t = tokens.fetch() ?: return@launch
            if (force || t != store.fcmTokenSent || store.serverDeviceId == null) account.registerDevice(t).onFailure { sync.registerDevice(t) }
        }
    }

    fun openLink(uri: Uri, serverNotificationId: String?) {
        if (serverNotificationId != null && store.current != null) viewModelScope.launch { account.markRead(listOf(serverNotificationId)) }
        _link.value = when (uri.host) {
            "task" -> uri.pathSegments.firstOrNull()?.let { Link.Task(it, uri.getQueryParameter("date")?.ifBlank { null }) } ?: Link.Today
            "notifications" -> Link.Notifications
            "new" -> Link.NewTask
            "update" -> { updater.undismiss(); viewModelScope.launch { updater.check() }; null }
            else -> Link.Today
        }
    }

    fun consumeLink() { _link.value = null }

    fun logout() {
        viewModelScope.launch {
            auth.logout()
            sync.cancelAll()
        }
    }

    fun installUpdate(m: UpdateManifest) { viewModelScope.launch { updater.downloadAndInstall(m) } }
    fun dismissUpdate(m: UpdateManifest) = updater.dismiss(m)
    fun checkForUpdate() { viewModelScope.launch { updater.check() } }

    /** True once per install, on Android 13+, while notifications aren't allowed yet. */
    fun shouldAskNotificationPermission(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 33 || store.askedNotificationPermission) return false
        val ctx = tokensContext
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) store.askedNotificationPermission = true
        return !granted
    }

    fun onNotificationPermission(granted: Boolean) {
        store.askedNotificationPermission = true
        if (granted) ensurePushRegistered(force = true)
    }

    fun dismissExpired() { _sessionExpired.value = false }
}
