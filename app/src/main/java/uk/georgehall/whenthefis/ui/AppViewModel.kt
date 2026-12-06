package uk.georgehall.whenthefis.ui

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
import javax.inject.Inject

/** Where a deep link (whenthef://task/{id}?date=...) should take the user. */
sealed interface Link {
    data class Task(val id: String, val date: String?) : Link
    data object Today : Link
    data object Notifications : Link
}

@HiltViewModel
class AppViewModel @Inject constructor(
    private val store: SessionStore,
    private val auth: AuthRepository,
    private val hub: HubRepository,
    private val account: AccountRepository,
    private val sync: SyncScheduler,
    private val tokens: PushTokens,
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

    init {
        viewModelScope.launch {
            // Show cached data straight away; never block the splash on the network.
            _ready.value = true
            auth.config().onSuccess { c -> _updateRequired.value = c.minAndroidVersion > BuildConfig.VERSION_CODE }
        }
        viewModelScope.launch { events.events.collect { _sessionExpired.value = true; hub.wipe() } }
    }

    fun onForeground() {
        if (store.current == null) return
        val now = System.currentTimeMillis()
        if (now - lastForegroundSync < 60_000) return
        lastForegroundSync = now
        viewModelScope.launch { hub.bootstrap() }
        ensurePushRegistered()
    }

    fun onSignedIn() {
        _sessionExpired.value = false
        lastForegroundSync = System.currentTimeMillis()
        sync.schedulePeriodic()
        viewModelScope.launch { hub.bootstrap() }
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

    fun dismissExpired() { _sessionExpired.value = false }
}
