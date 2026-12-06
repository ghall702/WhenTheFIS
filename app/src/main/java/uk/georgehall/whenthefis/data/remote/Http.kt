package uk.georgehall.whenthefis.data.remote

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import uk.georgehall.whenthefis.BuildConfig
import uk.georgehall.whenthefis.core.Session
import uk.georgehall.whenthefis.core.SessionStore
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val NO_AUTH = setOf("auth/login", "auth/refresh", "auth/signup", "auth/forgot-password", "config", "health")

/** Rewrites the host to the (overridable) base URL and adds the headers the API expects. */
class HeadersInterceptor(private val store: SessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val base = store.baseUrl.toHttpUrlOrNull()
        val path = original.url.encodedPath.substringAfter("/api/public/v1/", original.url.encodedPath.trimStart('/'))
        val url = if (base != null && store.baseUrl != BuildConfig.DEFAULT_BASE_URL) {
            val b = base.newBuilder()
            path.split('/').filter { it.isNotEmpty() }.forEach { b.addEncodedPathSegment(it) }
            for (i in 0 until original.url.querySize) b.addQueryParameter(original.url.queryParameterName(i), original.url.queryParameterValue(i))
            b.build()
        } else original.url
        val rb = original.newBuilder().url(url)
            .header("X-Client", "android")
            .header("X-App-Version", BuildConfig.VERSION_NAME)
            .header("X-Device-Id", store.deviceIdHeader)
            .header("Accept", "application/json")
        if (original.method == "POST" && original.header("Idempotency-Key") == null) rb.header("Idempotency-Key", UUID.randomUUID().toString())
        val token = store.current?.accessToken
        if (token != null && path !in NO_AUTH && original.header("Authorization") == null) rb.header("Authorization", "Bearer $token")
        return chain.proceed(rb.build())
    }
}

/** Fired when the refresh token is no longer accepted, so the UI can return to sign-in. */
@Singleton
class AuthEvents @Inject constructor() {
    val signedOut = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val events: SharedFlow<Unit> get() = signedOut
}

/**
 * Handles 401 token_expired by swapping the refresh token for a new pair once (serialised across threads),
 * then retrying the original request.
 */
class TokenAuthenticator(
    private val store: SessionStore,
    private val json: Json,
    private val events: AuthEvents,
    private val refreshClient: () -> OkHttpClient,
) : Authenticator {
    private val lock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= 2) return null
        val path = response.request.url.encodedPath
        if (path.endsWith("auth/refresh") || path.endsWith("auth/login")) return null
        val code = runCatching { json.decodeFromString(ApiErrorBody.serializer(), response.peekBody(4096).string()).code }.getOrNull()
        val sentToken = response.request.header("Authorization")?.removePrefix("Bearer ")
        synchronized(lock) {
            val current = store.current ?: return null
            // Another thread already refreshed: just retry with the new token.
            if (sentToken != null && sentToken != current.accessToken) return response.request.withToken(current.accessToken)
            if (code != null && code != "token_expired") return null
            val fresh = refresh(current) ?: run {
                store.clear(); events.signedOut.tryEmit(Unit); return null
            }
            store.save(fresh)
            return response.request.withToken(fresh.accessToken)
        }
    }

    private fun refresh(s: Session): Session? {
        if (s.refreshToken.isBlank()) return null
        val body = json.encodeToString(RefreshRequest.serializer(), RefreshRequest(s.refreshToken)).toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url(BuildConfig.DEFAULT_BASE_URL + "auth/refresh").post(body) // host rewritten by HeadersInterceptor
            .header("X-Client", "android").header("X-App-Version", BuildConfig.VERSION_NAME).header("X-Device-Id", store.deviceIdHeader)
            .build()
        return runCatching {
            refreshClient().newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val env = json.decodeFromString(Envelope.serializer(AuthResponse.serializer()), r.body!!.string())
                val a = env.data
                Session(a.accessToken, a.refreshToken, a.expiresAt, a.profile?.id ?: s.profileId, a.profile?.displayName ?: s.displayName, a.isAdmin)
            }
        }.getOrNull()
    }

    private fun Request.withToken(t: String) = newBuilder().header("Authorization", "Bearer $t").build()
    private fun responseCount(r: Response): Int { var n = 1; var p = r.priorResponse; while (p != null) { n++; p = p.priorResponse }; return n }
}
