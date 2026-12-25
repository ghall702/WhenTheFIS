package uk.georgehall.whenthefis.data.repo

import android.os.Build
import kotlinx.serialization.json.JsonObject
import uk.georgehall.whenthefis.BuildConfig
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.remote.DeviceDto
import uk.georgehall.whenthefis.data.remote.DevicePatch
import uk.georgehall.whenthefis.data.remote.DeviceRequest
import uk.georgehall.whenthefis.data.remote.DeviceTestResult
import uk.georgehall.whenthefis.data.remote.HubApi
import uk.georgehall.whenthefis.data.remote.MeDto
import uk.georgehall.whenthefis.data.remote.NotificationsPage
import uk.georgehall.whenthefis.data.remote.ReadRequest
import uk.georgehall.whenthefis.data.remote.apiCall
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Profile preferences, registered devices and the notification inbox. */
@Singleton
class AccountRepository @Inject constructor(
    private val api: HubApi,
    private val store: SessionStore,
    private val hub: HubRepository,
) {
    suspend fun me(): Result<MeDto> = apiCall { api.me().data.also { m -> m.profile?.let { store.kioskAccount = !it.inHousehold } } }

    /** One-time signed-in link to the website's notification settings. Never cached: fetch on every tap. */
    suspend fun notificationSettingsLink(): Result<uk.georgehall.whenthefis.data.remote.NotificationSettingsLinkDto> =
        apiCall { api.notificationSettingsLink().data }

    /** PATCH /me. Pass JsonNull for a time to switch it off. */
    suspend fun updatePrefs(patch: JsonObject): Result<Unit> = apiCall { api.updateMe(patch); Unit }

    suspend fun devices(): Result<List<DeviceDto>> = apiCall { api.devices().data }

    /** Registers (or refreshes) this phone for push and remembers the server's device id for X-Device-Id. */
    suspend fun registerDevice(fcmToken: String): Result<DeviceDto> = apiCall {
        val d = api.registerDevice(
            DeviceRequest(
                fcmToken = fcmToken,
                deviceName = listOf(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).distinct().joinToString(" "),
                appVersion = BuildConfig.VERSION_NAME,
                osVersion = "Android ${Build.VERSION.RELEASE}",
                // Whether this device gets reminders is set on the website now; don't override it here.
            ),
            UUID.randomUUID().toString(),
        ).data
        store.serverDeviceId = d.id
        store.fcmTokenSent = fcmToken
        store.lastDeviceRegisterAt = System.currentTimeMillis()
        d
    }

    suspend fun updateDevice(id: String, patch: DevicePatch): Result<DeviceDto> = apiCall { api.updateDevice(id, patch).data }
    suspend fun deleteDevice(id: String): Result<Unit> = apiCall {
        api.deleteDevice(id)
        if (id == store.serverDeviceId) { store.serverDeviceId = null; store.fcmTokenSent = null }
    }
    suspend fun testDevice(id: String): Result<DeviceTestResult> = apiCall { api.testDevice(id, UUID.randomUUID().toString()).data }

    suspend fun notifications(): Result<NotificationsPage> = apiCall {
        api.notifications(100).data.also { hub.setUnread(it.unread) }
    }

    suspend fun markRead(ids: List<String>? = null, all: Boolean = false): Result<Int> = apiCall {
        val r = api.markRead(ReadRequest(ids?.takeIf { it.isNotEmpty() }, all.takeIf { it }), UUID.randomUUID().toString()).data
        (r.unread ?: 0).also { hub.setUnread(it) }
    }

    val currentDeviceId: String? get() = store.serverDeviceId
}
