package uk.georgehall.whenthefis.data.remote

import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

/** A failed API call, with the server's error code (token_expired, pending_approval, not_found, ...). */
class ApiException(val code: String, override val message: String, val status: Int = 0) : Exception(message) {
    val isOffline get() = code == "offline"
    /** Retrying later could succeed (network/server trouble), as opposed to a request the server rejected. */
    val isTransient get() = isOffline || status >= 500 || status == 429 || status == 0
}

private val errJson = Json { ignoreUnknownKeys = true }

fun Throwable.toApiException(): ApiException = when (this) {
    is ApiException -> this
    is HttpException -> {
        val raw = runCatching { response()?.errorBody()?.string() }.getOrNull()
        val body = raw?.let { runCatching { errJson.decodeFromString(ApiErrorBody.serializer(), it) }.getOrNull() }
        ApiException(body?.code ?: "server_error", body?.error ?: "Server error (${code()})", code())
    }
    is IOException -> ApiException("offline", "You're offline. Changes will sync when you're back.", 0)
    else -> ApiException("server_error", message ?: "Something went wrong", 0)
}

suspend fun <T> apiCall(block: suspend () -> T): Result<T> =
    try { Result.success(block()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Result.failure(e.toApiException()) }

val Throwable.userMessage: String
    get() = (this as? ApiException)?.message ?: toApiException().message
