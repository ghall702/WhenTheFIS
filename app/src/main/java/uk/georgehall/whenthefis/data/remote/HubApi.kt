package uk.georgehall.whenthefis.data.remote

import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** REST client for /api/public/v1. Paths are relative to the configurable base URL. */
interface HubApi {
    // ---- Auth (no bearer) ----
    @POST("auth/login") suspend fun login(@Body body: LoginRequest): Envelope<AuthResponse>
    @POST("auth/refresh") suspend fun refresh(@Body body: RefreshRequest): Envelope<AuthResponse>
    @POST("auth/signup") suspend fun signup(@Body body: SignupRequest): Envelope<SignupResponse>
    @POST("auth/forgot-password") suspend fun forgotPassword(@Body body: EmailRequest): Envelope<OkResponse>
    @POST("auth/logout") suspend fun logout(@Body body: LogoutRequest): Envelope<OkResponse>

    @GET("config") suspend fun config(): Envelope<ConfigDto>

    // ---- Profile ----
    @GET("me") suspend fun me(): Envelope<MeDto>
    @PATCH("me") suspend fun updateMe(@Body body: JsonObject): Envelope<OkResponse>

    // ---- Board ----
    @GET("bootstrap") suspend fun bootstrap(@Query("date") date: String): Envelope<BootstrapDto>
    @GET("today") suspend fun today(@Query("date") date: String, @Query("person") person: String? = null): Envelope<TodayDto>
    @GET("range") suspend fun range(@Query("from") from: String, @Query("to") to: String, @Query("person") person: String? = null): Envelope<List<RangeDayDto>>

    // ---- Tasks ----
    @GET("tasks") suspend fun tasks(@Query("archived") archived: Boolean? = null): Envelope<List<TaskDto>>
    @GET("tasks/{id}") suspend fun task(@Path("id") id: String): Envelope<TaskDto>
    @POST("tasks") suspend fun createTask(@Body body: JsonObject, @Header("Idempotency-Key") key: String): Envelope<TaskDto>
    @PATCH("tasks/{id}") suspend fun updateTask(@Path("id") id: String, @Body body: JsonObject): Envelope<TaskDto>
    @GET("me/notification-settings-link") suspend fun notificationSettingsLink(): Envelope<NotificationSettingsLinkDto>
    @DELETE("tasks/{id}") suspend fun deleteTask(@Path("id") id: String): Envelope<OkResponse>
    @POST("tasks/{id}/complete") suspend fun complete(@Path("id") id: String, @Body body: CompleteRequest, @Header("Idempotency-Key") key: String): Envelope<JsonObject>
    @POST("tasks/{id}/undo") suspend fun undo(@Path("id") id: String, @Body body: CompleteRequest, @Header("Idempotency-Key") key: String): Envelope<JsonObject>
    @POST("tasks/{id}/transfer") suspend fun transfer(@Path("id") id: String, @Body body: TransferRequest, @Header("Idempotency-Key") key: String): Envelope<JsonObject>
    @DELETE("transfers/{id}") suspend fun deleteTransfer(@Path("id") id: String): Envelope<OkResponse>

    // ---- Devices & notifications ----
    @GET("devices") suspend fun devices(): Envelope<List<DeviceDto>>
    @POST("devices") suspend fun registerDevice(@Body body: DeviceRequest, @Header("Idempotency-Key") key: String): Envelope<DeviceDto>
    @PATCH("devices/{id}") suspend fun updateDevice(@Path("id") id: String, @Body body: DevicePatch): Envelope<DeviceDto>
    @DELETE("devices/{id}") suspend fun deleteDevice(@Path("id") id: String): Envelope<OkResponse>
    @POST("devices/{id}/test") suspend fun testDevice(@Path("id") id: String, @Header("Idempotency-Key") key: String): Envelope<DeviceTestResult>

    @GET("notifications") suspend fun notifications(@Query("limit") limit: Int = 50): Envelope<NotificationsPage>
    @POST("notifications/read") suspend fun markRead(@Body body: ReadRequest, @Header("Idempotency-Key") key: String): Envelope<OkResponse>
    @POST("reminders/snooze") suspend fun snooze(@Body body: SnoozeRequest, @Header("Idempotency-Key") key: String): Envelope<SnoozeResponse>

    // ---- Copilot ----
    @POST("copilot") suspend fun copilot(@Body body: CopilotRequest, @Header("Idempotency-Key") key: String): Envelope<CopilotResponse>
}
