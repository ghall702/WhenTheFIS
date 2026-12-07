package uk.georgehall.whenthefis.data.repo

import okhttp3.Cache
import uk.georgehall.whenthefis.core.Session
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.remote.ApiException
import uk.georgehall.whenthefis.data.remote.ConfigDto
import uk.georgehall.whenthefis.data.remote.EmailRequest
import uk.georgehall.whenthefis.data.remote.HubApi
import uk.georgehall.whenthefis.data.remote.LoginRequest
import uk.georgehall.whenthefis.data.remote.LogoutRequest
import uk.georgehall.whenthefis.data.remote.SignupRequest
import uk.georgehall.whenthefis.data.remote.apiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val api: HubApi,
    private val store: SessionStore,
    private val hub: HubRepository,
    private val cache: Cache,
) {
    val session = store.session

    suspend fun login(email: String, password: String): Result<Session> = apiCall {
        val a = api.login(LoginRequest(email.trim(), password)).data
        val p = a.profile ?: throw ApiException("unauthorized", "Wrong email or password", 401)
        if (p.disabled) throw ApiException("account_disabled", "This account has been disabled", 403)
        if (!p.approved) throw ApiException("pending_approval", "Your account is waiting for approval by an admin.", 403)
        hub.wipe()
        Session(a.accessToken, a.refreshToken, a.expiresAt, p.id, p.displayName, a.isAdmin).also { store.save(it) }
    }

    /** Returns confirm_email or pending_approval. */
    suspend fun signup(email: String, password: String, name: String): Result<String> = apiCall {
        api.signup(SignupRequest(email.trim(), password, name.trim())).data.status
    }

    suspend fun forgotPassword(email: String): Result<Unit> = apiCall { api.forgotPassword(EmailRequest(email.trim())); Unit }

    suspend fun config(): Result<ConfigDto> = apiCall { api.config().data }

    /** Ends the session server-side (and unregisters this device's push), then clears everything local. */
    suspend fun logout() {
        runCatching { hub.flushOutbox() }
        apiCall { api.logout(LogoutRequest(store.serverDeviceId)) }
        store.clear()
        store.kioskAccount = false
        hub.wipe()
        runCatching { cache.evictAll() }
    }
}
