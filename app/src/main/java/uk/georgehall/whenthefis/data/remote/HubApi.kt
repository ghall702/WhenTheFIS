package uk.georgehall.whenthefis.data.remote

import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.PUT
import retrofit2.http.Query
import okhttp3.RequestBody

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
    @GET("today") suspend fun today(@Query("date") date: String, @Query("person") person: String? = null, @Query("kitchen") kitchen: Boolean? = null): Envelope<TodayDto>
    @GET("sync") suspend fun sync(): Envelope<SyncDto>
    @GET("range") suspend fun range(@Query("from") from: String, @Query("to") to: String, @Query("person") person: String? = null): Envelope<List<RangeDayDto>>

    // ---- Tasks ----
    @GET("tasks") suspend fun tasks(@Query("archived") archived: Boolean? = null, @Query("state") state: String? = null): Envelope<List<TaskDto>>
    @GET("tasks/similar") suspend fun similarTasks(
        @Query("title") title: String, @Query("assignee_type") assigneeType: String,
        @Query("assignee_id") assigneeId: String?, @Query("start_date") startDate: String,
    ): Envelope<List<SimilarTaskDto>>
    @GET("archive") suspend fun archive(
        @Query("q") q: String?, @Query("person") person: String?, @Query("from") from: String?, @Query("to") to: String?,
        @Query("limit") limit: Int = 50, @Query("offset") offset: Int = 0,
    ): Envelope<ArchivePage>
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

    // ---- The Good Stuff ----
    @GET("good-stuff/capabilities") suspend fun goodStuffCapabilities(): Envelope<GoodStuffCapabilities>
    @GET("good-stuff/home") suspend fun goodStuffHome(): Envelope<GoodStuffHomeDto>
    @GET("good-stuff/upcoming") suspend fun goodStuffUpcoming(@Query("limit") limit: Int = 20, @Query("cursor") cursor: String? = null): Envelope<OccurrencePage>
    @GET("good-stuff/past") suspend fun goodStuffPast(@Query("limit") limit: Int = 20, @Query("cursor") cursor: String? = null, @Query("include_hidden") includeHidden: Boolean? = null): Envelope<OccurrencePage>
    @GET("good-stuff/idle") suspend fun goodStuffIdle(): Envelope<IdleDto>
    @GET("good-stuff/ideas") suspend fun ideas(@Query("state") state: String = "active"): Envelope<List<IdeaDto>>
    @POST("good-stuff/ideas") suspend fun createIdea(@Body body: IdeaRequest, @Header("Idempotency-Key") key: String): Envelope<IdeaDto>
    @PATCH("good-stuff/ideas/{id}") suspend fun updateIdea(@Path("id") id: String, @Body body: JsonObject): Envelope<IdeaDto>
    @POST("good-stuff/ideas/{id}/archive") suspend fun archiveIdea(@Path("id") id: String, @Body body: JsonObject = JsonObject(emptyMap())): Envelope<IdeaDto>
    @POST("good-stuff/ideas/{id}/restore") suspend fun restoreIdea(@Path("id") id: String, @Body body: JsonObject = JsonObject(emptyMap())): Envelope<IdeaDto>
    @POST("good-stuff/ideas/{id}/schedule") suspend fun scheduleIdea(@Path("id") id: String, @Body body: ScheduleIdeaRequest, @Header("Idempotency-Key") key: String): Envelope<ScheduleIdeaResponse>
    @POST("good-stuff/ideas/{id}/return") suspend fun returnIdea(@Path("id") id: String, @Body body: JsonObject = JsonObject(emptyMap())): Envelope<ReturnIdeaResponse>
    @GET("good-stuff/memories/{id}/{date}") suspend fun memory(@Path("id") id: String, @Path("date") date: String): Envelope<MemoryDto>
    @PUT("good-stuff/memories/{id}/{date}") suspend fun saveMemory(@Path("id") id: String, @Path("date") date: String, @Body body: MemoryNoteRequest): Envelope<MemoryDto>
    @DELETE("good-stuff/memories/{id}/{date}") suspend fun deleteMemory(@Path("id") id: String, @Path("date") date: String): Envelope<kotlinx.serialization.json.JsonElement>
    @POST("good-stuff/memories/{id}/{date}/hide") suspend fun hideMemory(@Path("id") id: String, @Path("date") date: String, @Body body: JsonObject = JsonObject(emptyMap())): Envelope<kotlinx.serialization.json.JsonElement>
    @POST("good-stuff/memories/{id}/{date}/restore") suspend fun restoreMemory(@Path("id") id: String, @Path("date") date: String, @Body body: JsonObject = JsonObject(emptyMap())): Envelope<kotlinx.serialization.json.JsonElement>
    @POST("good-stuff/memories/{id}/{date}/photo") suspend fun uploadMemoryPhoto(@Path("id") id: String, @Path("date") date: String, @Body jpeg: RequestBody, @Header("Idempotency-Key") key: String): Envelope<MemoryDto>
    @DELETE("good-stuff/memories/{id}/{date}/photo") suspend fun deleteMemoryPhoto(@Path("id") id: String, @Path("date") date: String): Envelope<kotlinx.serialization.json.JsonElement>

    // ---- Slideshow photos ----
    @GET("slideshow/photos") suspend fun slideshowPhotos(): Envelope<List<SlideshowPhotoDto>>
    @POST("slideshow/photos") suspend fun uploadSlideshowPhoto(
        @Body jpeg: RequestBody,
        @Query("crop_x") x: Int?, @Query("crop_y") y: Int?, @Query("crop_width") width: Int?,
        @Header("Idempotency-Key") key: String,
    ): Envelope<SlideshowPhotoDto>
    @PATCH("slideshow/photos/{id}") suspend fun recropSlideshowPhoto(@Path("id") id: String, @Body body: RecropRequest): Envelope<SlideshowPhotoDto>
    @DELETE("slideshow/photos/{id}") suspend fun deleteSlideshowPhoto(@Path("id") id: String): Envelope<kotlinx.serialization.json.JsonElement>

    // ---- Copilot ----
    @POST("copilot") suspend fun copilot(@Body body: CopilotRequest, @Header("Idempotency-Key") key: String): Envelope<CopilotResponse>
}
