package uk.georgehall.whenthefis.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.remote.ApiException
import uk.georgehall.whenthefis.data.remote.HubApi
import uk.georgehall.whenthefis.data.remote.apiCall
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.widget.WidgetUpdater
import javax.inject.Inject
import javax.inject.Singleton

/** Refetch when asked to, when the server sent no stamp, or when it differs from the last one seen. */
fun stampChanged(server: String, last: String?, force: Boolean = false): Boolean = force || server.isEmpty() || server != last

/** How fresh the list on screen is. */
data class SyncHealth(
    val lastSuccessAt: Long? = null,
    val failures: Int = 0,
    val online: Boolean = true,
) {
    /** "Reconnecting…" rather than "Updated": three failed checks, offline, or nothing new for 3 minutes. */
    fun isStale(now: Long = System.currentTimeMillis()): Boolean =
        failures >= 3 || !online || (lastSuccessAt != null && now - lastSuccessAt > 3 * 60_000L)
}

/**
 * Keeps every screen current without relying on push alone. Push "sync" pings get here straight away; between
 * them, a cheap GET /sync each minute while any screen is visible (and every 15 minutes in the background)
 * compares the server's stamp and refetches only when it changed. Display screens (the kitchen account, or the
 * kitchen screen open) keep polling while the screen is on, react to the network coming back, and rest
 * between midnight and 06:00 like the website's kitchen page.
 */
@Singleton
class LiveSync @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val api: HubApi,
    private val hub: HubRepository,
    private val store: SessionStore,
    private val widgets: WidgetUpdater,
    private val nowBar: uk.georgehall.whenthefis.push.NowBar,
) {
    private val _health = MutableStateFlow(SyncHealth())
    val health: StateFlow<SyncHealth> = _health.asStateFlow()

    /** Fires after the cache was refreshed with new data, so screens with their own windows can refetch. */
    private val _changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val changed = _changed.asSharedFlow()

    private val kick = Channel<Boolean>(Channel.CONFLATED) // true = refetch even if the stamp matches
    private val lock = Mutex()
    @Volatile var pollSeconds = 60
    /** True while a screen is visible (the foreground loop runs). */
    @Volatile var visible = false
        private set
    /** The kitchen display screen is open. */
    @Volatile var displayOpen = false

    private val displayMode get() = store.isKiosk || displayOpen

    fun noteSuccess(at: Long = System.currentTimeMillis()) = _health.update { SyncHealth(lastSuccessAt = at, failures = 0, online = true) }

    private fun noteFailure(e: Throwable?) {
        val offline = (e as? ApiException)?.isOffline == true || !networkUp()
        _health.update { it.copy(failures = it.failures + 1, online = !offline) }
    }

    /** Asks the next loop turn to check now (a push arrived, the app resumed, the network came back). */
    fun poke(force: Boolean = false) { kick.trySend(force) }

    /**
     * One check: GET /sync, and a full refetch if the stamp moved (or [force]). Returns whether it succeeded.
     */
    suspend fun check(force: Boolean = false): Boolean = lock.withLock {
        if (store.current == null) return true
        val r = apiCall { api.sync().data }
        val s = r.getOrElse { noteFailure(it); return false }
        UkTime.syncWith(s.serverTime)
        pollSeconds = s.pollSeconds.coerceIn(15, 600)
        if (stampChanged(s.stamp, store.syncStamp, force)) {
            val b = hub.bootstrap(s.today ?: UkTime.todayIso())
            if (b.isFailure) { noteFailure(b.exceptionOrNull()); return false }
            store.syncStamp = s.stamp
            widgets.updateAll()
            _changed.tryEmit(Unit)
        } else {
            // Nothing new, but make sure "What's next" is still there (and moved on if time has passed).
            runCatching { nowBar.refresh() }
        }
        noteSuccess()
        true
    }

    /** Runs while a screen is visible (tie it to repeatOnLifecycle(STARTED)). */
    suspend fun foregroundLoop() {
        visible = true
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { poke(force = displayMode) }
        }
        runCatching { cm?.registerDefaultNetworkCallback(cb) }
        try {
            var day = UkTime.todayIso()
            var force = false
            while (true) {
                val now = UkTime.now()
                if (displayMode && now.hour < 6) {
                    // Overnight rest for display screens; wake at 06:00 (or when poked).
                    val wake = now.toLocalDate().atTime(6, 0).atZone(UkTime.ZONE).toInstant().toEpochMilli() - (System.currentTimeMillis() + UkTime.skewMs)
                    force = withTimeoutOrNull(wake.coerceIn(60_000L, 6 * 3_600_000L)) { kick.receive() } ?: true
                    continue
                }
                val today = UkTime.todayIso()
                if (today != day) { day = today; force = true }
                val ok = check(force)
                force = false
                val f = _health.value.failures
                val wait = if (ok) pollSeconds * 1000L else when (f) { 1 -> 5_000L; 2 -> 15_000L; 3 -> 30_000L; else -> 60_000L }
                force = withTimeoutOrNull(wait) { kick.receive() } ?: false
            }
        } finally {
            visible = false
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
    }

    private fun networkUp(): Boolean = runCatching {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)
}
