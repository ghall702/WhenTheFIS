package uk.georgehall.whenthefis.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.remote.DeviceDto
import uk.georgehall.whenthefis.data.remote.DevicePatch
import uk.georgehall.whenthefis.data.remote.ProfileDto
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.AccountRepository
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.push.PushTokens
import uk.georgehall.whenthefis.widget.WidgetUpdater
import javax.inject.Inject

data class SettingsUi(
    val profile: ProfileDto? = null,
    val isAdmin: Boolean = false,
    val devices: List<DeviceDto> = emptyList(),
    val thisDeviceId: String? = null,
    val pushAvailable: Boolean = false,
    val remindersHere: Boolean = true,
    val widgetPerson: String = "me",
    val baseUrl: String = "",
    val busy: Boolean = false,
    val autoUpdateCheck: Boolean = true,
    val autoUpdateDownload: Boolean = true,
    val kioskAccount: Boolean = false,
    val kioskOverride: Boolean = false,
    val openingNotificationSettings: Boolean = false,
    val themeId: String = "android14",
    val chime: Boolean = true,
    val liveUpdates: Boolean = true,
    val widgetTextSize: Int = 1,
    val nowBarPinned: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val account: AccountRepository,
    private val hub: HubRepository,
    private val store: SessionStore,
    private val tokens: PushTokens,
    private val widgets: WidgetUpdater,
    val updater: uk.georgehall.whenthefis.update.AppUpdater,
) : ViewModel() {
    private val _ui = MutableStateFlow(SettingsUi(isAdmin = store.current?.isAdmin == true, baseUrl = store.baseUrl, remindersHere = store.remindersEnabled, widgetPerson = store.widgetPerson, autoUpdateCheck = store.autoUpdateCheck, autoUpdateDownload = store.autoUpdateDownload, kioskAccount = store.kioskAccount, kioskOverride = store.kioskOverride, themeId = store.themeId, chime = store.chimeEnabled, liveUpdates = store.liveUpdates, widgetTextSize = store.widgetTextSize, nowBarPinned = store.nowBarPinned))
    val ui = _ui.asStateFlow()
    private val events = Channel<String>(Channel.BUFFERED)
    val messages = events.receiveAsFlow()

    init {
        viewModelScope.launch { hub.observeMe().collect { p -> if (p != null) _ui.update { it.copy(profile = p) } } }
        refresh()
    }

    fun refresh() = viewModelScope.launch {
        _ui.update { it.copy(pushAvailable = tokens.available, thisDeviceId = store.serverDeviceId) }
        account.me().onSuccess { me -> _ui.update { it.copy(profile = me.profile ?: it.profile, isAdmin = me.isAdmin) } }
        loadDevices()
    }

    private suspend fun loadDevices() {
        account.devices().onSuccess { d -> _ui.update { it.copy(devices = d, thisDeviceId = store.serverDeviceId) } }
    }

    /** Applies a profile change locally and PATCHes /me; reverts on failure. */
    private fun patchMe(local: (ProfileDto) -> ProfileDto, body: kotlinx.serialization.json.JsonObject) {
        val before = _ui.value.profile ?: return
        _ui.update { it.copy(profile = local(before)) }
        viewModelScope.launch {
            account.updatePrefs(body).onSuccess { hub.bootstrap() }.onFailure { e ->
                _ui.update { it.copy(profile = before) }; events.send(e.userMessage)
            }
        }
    }

    fun setName(n: String) = patchMe({ it.copy(displayName = n) }, buildJsonObject { put("display_name", JsonPrimitive(n.trim())) })
    fun setColour(c: String) = patchMe({ it.copy(colour = c) }, buildJsonObject { put("colour", JsonPrimitive(c)) })
    fun setNotify(on: Boolean) = patchMe({ it.copy(notifyEnabled = on) }, buildJsonObject { put("notify_enabled", JsonPrimitive(on)) })
    fun setActivity(on: Boolean) = patchMe({ it.copy(notifyActivity = on) }, buildJsonObject { put("notify_activity", JsonPrimitive(on)) })
    fun setIncludeEither(on: Boolean) = patchMe({ it.copy(includeEither = on) }, buildJsonObject { put("include_either", JsonPrimitive(on)) })

    /** field: quiet_start | quiet_end | summary_time | evening_check_time; null switches it off. */
    fun setTime(field: String, value: String?) = patchMe(
        { p ->
            when (field) {
                "quiet_start" -> p.copy(quietStart = value); "quiet_end" -> p.copy(quietEnd = value)
                "summary_time" -> p.copy(summaryTime = value); else -> p.copy(eveningCheckTime = value)
            }
        },
        buildJsonObject { put(field, value?.let { JsonPrimitive(it) } ?: JsonNull) },
    )

    fun setRemindersHere(on: Boolean) {
        store.remindersEnabled = on
        _ui.update { it.copy(remindersHere = on) }
        val id = store.serverDeviceId ?: return
        viewModelScope.launch { account.updateDevice(id, DevicePatch(remindersEnabled = on)).onFailure { events.send(it.userMessage) }; loadDevices() }
    }

    /**
     * "Notification settings": fetch a fresh one-time signed-in link every tap (never cached) and hand it to
     * [open]; if that fails or the server says we're not signed in, open the plain page to sign in on the web.
     */
    fun openNotificationSettings(open: (String) -> Unit) {
        if (_ui.value.openingNotificationSettings) return
        _ui.update { it.copy(openingNotificationSettings = true) }
        viewModelScope.launch {
            val link = account.notificationSettingsLink().getOrNull()
            open(link?.url?.takeIf { link.signedIn && it.isNotBlank() } ?: webNotificationsPage())
            _ui.update { it.copy(openingNotificationSettings = false) }
        }
    }

    /** https://<server>/notifications, following any server override. */
    private fun webNotificationsPage(): String {
        val u = android.net.Uri.parse(store.baseUrl)
        return "${u.scheme ?: "https"}://${u.encodedAuthority ?: "whenthefis.george-hall.uk"}/notifications"
    }

    fun setKioskOverride(v: Boolean) { store.kioskOverride = v; _ui.update { it.copy(kioskOverride = v) } }

    fun checkForUpdate() { viewModelScope.launch { updater.check() } }
    fun installUpdate(m: uk.georgehall.whenthefis.update.UpdateManifest) { updater.undismiss(); viewModelScope.launch { updater.downloadAndInstall(m) } }
    fun setAutoUpdateCheck(v: Boolean) { store.autoUpdateCheck = v; _ui.update { it.copy(autoUpdateCheck = v) } }
    fun setAutoUpdateDownload(v: Boolean) { store.autoUpdateDownload = v; _ui.update { it.copy(autoUpdateDownload = v) } }

    fun setTheme(id: String) {
        val t = uk.georgehall.whenthefis.ui.theme.Themes.byId(id)
        store.themeId = t.id
        uk.georgehall.whenthefis.ui.theme.Themes.current = t
        _ui.update { it.copy(themeId = t.id) }
        viewModelScope.launch { widgets.updateAll() }
    }
    fun setChime(v: Boolean) { store.chimeEnabled = v; _ui.update { it.copy(chime = v) } }
    fun setLiveUpdates(v: Boolean) { store.liveUpdates = v; _ui.update { it.copy(liveUpdates = v) }; viewModelScope.launch { widgets.updateAll() } }

    fun setNowBarPinned(v: Boolean) {
        store.nowBarPinned = v
        _ui.update { it.copy(nowBarPinned = v) }
        viewModelScope.launch { widgets.updateAll() }
    }

    fun setWidgetTextSize(i: Int) {
        store.widgetTextSize = i
        _ui.update { it.copy(widgetTextSize = i) }
        viewModelScope.launch { widgets.updateAll() }
    }

    fun setWidgetPerson(p: String) {
        store.widgetPerson = p
        _ui.update { it.copy(widgetPerson = p) }
        viewModelScope.launch { widgets.updateAll() }
    }

    fun registerThisDevice() = viewModelScope.launch {
        _ui.update { it.copy(busy = true) }
        val t = tokens.fetch()
        if (t == null) events.send("Push isn't available in this build")
        else account.registerDevice(t).onSuccess { events.send("This phone will get reminders") }.onFailure { events.send(it.userMessage) }
        loadDevices()
        _ui.update { it.copy(busy = false, thisDeviceId = store.serverDeviceId) }
    }

    fun test(d: DeviceDto) = viewModelScope.launch {
        account.testDevice(d.id).onSuccess { r ->
            events.send(
                when {
                    !r.pushConfigured -> "The server hasn't got push set up yet"
                    r.status == "sent" -> "Test sent to ${d.deviceName ?: "device"}"
                    else -> "Test ${r.status ?: "queued"}"
                },
            )
        }.onFailure { events.send(it.userMessage) }
        loadDevices()
    }

    fun remove(d: DeviceDto) = viewModelScope.launch {
        account.deleteDevice(d.id).onSuccess { events.send("Removed") }.onFailure { events.send(it.userMessage) }
        loadDevices()
    }

    fun setBaseUrl(url: String) { store.baseUrl = url; _ui.update { it.copy(baseUrl = store.baseUrl) } }
}
