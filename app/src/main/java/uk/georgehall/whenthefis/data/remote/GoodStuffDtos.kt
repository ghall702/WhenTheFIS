package uk.georgehall.whenthefis.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---- The Good Stuff (contract 1.5.0) ----

/** Which parts are switched on. Unknown keys are ignored, and anything missing counts as off. */
@Serializable
data class GoodStuffFeatures(
    @SerialName("good_stuff") val goodStuff: Boolean = false,
    val ideas: Boolean = false,
    val memories: Boolean = false,
    @SerialName("memory_photos") val memoryPhotos: Boolean = false,
    @SerialName("idle_display") val idleDisplay: Boolean = false,
    @SerialName("shared_summary") val sharedSummary: Boolean = false,
    @SerialName("occurrence_edits") val occurrenceEdits: Boolean = false,
)

@Serializable
data class GoodStuffLimits(
    @SerialName("title_max") val titleMax: Int = 200,
    @SerialName("notes_max") val notesMax: Int = 5000,
    @SerialName("memory_note_max") val memoryNoteMax: Int = 2000,
    @SerialName("memory_photo_max_bytes") val memoryPhotoMaxBytes: Long = 10_000_000,
    @SerialName("memory_photo_max_megapixels") val memoryPhotoMaxMegapixels: Double = 12.5,
)

@Serializable
data class GoodStuffCapabilities(
    @SerialName("contract_version") val contractVersion: String = "",
    val features: GoodStuffFeatures = GoodStuffFeatures(),
    val limits: GoodStuffLimits = GoodStuffLimits(),
)

@Serializable
data class RefreshBlock(
    @SerialName("server_time") val serverTime: String? = null,
    val today: String? = null,
    val timezone: String? = null,
    /** The instant of the next UK midnight: refetch then. */
    @SerialName("next_refresh_at") val nextRefreshAt: String? = null,
)

@Serializable
data class MemoryBrief(
    val exists: Boolean = false,
    @SerialName("has_note") val hasNote: Boolean = false,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    val hidden: Boolean = false,
    val note: String? = null,
    val revision: Int? = null,
)

/** One date of a Good Stuff plan. */
@Serializable
data class OccurrenceDto(
    @SerialName("occurrence_key") val occurrenceKey: String,
    @SerialName("appointment_id") val appointmentId: String,
    val title: String,
    val date: String,
    val time: String? = null,
    @SerialName("days_until") val daysUntil: Int = 0,
    val recurring: Boolean = false,
    val revision: Int = 1,
    @SerialName("days_ago") val daysAgo: Int? = null,
    val memory: MemoryBrief? = null,
)

@Serializable
data class SummaryDto(
    val today: Int = 0,
    @SerialName("this_week") val thisWeek: Int = 0,
    @SerialName("this_month") val thisMonth: Int = 0,
    @SerialName("week_starts") val weekStarts: String? = null,
    @SerialName("month_starts") val monthStarts: String? = null,
    val available: Boolean = false,
)

@Serializable
data class GoodStuffHomeDto(
    val items: List<OccurrenceDto> = emptyList(),
    val refresh: RefreshBlock? = null,
    val summary: SummaryDto? = null,
)

@Serializable
data class OccurrencePage(
    val items: List<OccurrenceDto> = emptyList(),
    @SerialName("next_cursor") val nextCursor: String? = null,
    val end: Boolean = true,
    @SerialName("truncated_at_horizon") val truncatedAtHorizon: Boolean = false,
    val refresh: RefreshBlock? = null,
)

@Serializable
data class IdeaDto(
    val id: String,
    val title: String,
    val notes: String? = null,
    /** active | scheduled | archived; scheduled exactly when task_id is set. */
    val state: String = "active",
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("created_by") val createdBy: String? = null,
    val revision: Int = 1,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class IdeaRequest(val title: String, val notes: String? = null)

@Serializable
data class ScheduleIdeaRequest(
    val date: String,
    val time: String? = null,
    @SerialName("assignee_type") val assigneeType: String = "either",
    @SerialName("assignee_id") val assigneeId: String? = null,
    @SerialName("display_on_idle") val displayOnIdle: Boolean? = null,
)

@Serializable
data class ScheduleIdeaResponse(
    val idea: IdeaDto,
    val appointment: TaskDto? = null,
    @SerialName("already_scheduled") val alreadyScheduled: Boolean = false,
)

@Serializable
data class ReturnIdeaResponse(val idea: IdeaDto, @SerialName("archived_appointment_id") val archivedAppointmentId: String? = null)

@Serializable
data class MemoryDto(
    @SerialName("occurrence_key") val occurrenceKey: String? = null,
    @SerialName("appointment_id") val appointmentId: String,
    val date: String,
    val exists: Boolean = false,
    val note: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    /** Private link valid for about an hour. Never keep it longer: fetch the memory again. */
    @SerialName("photo_url") val photoUrl: String? = null,
    @SerialName("photo_url_expires_in_seconds") val photoUrlExpiresInSeconds: Int? = null,
    val hidden: Boolean = false,
    val revision: Int? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class MemoryNoteRequest(val note: String?)

@Serializable
data class IdleItem(val title: String, val date: String, @SerialName("days_until") val daysUntil: Int = 0)

@Serializable
data class IdleDto(val enabled: Boolean = false, val items: List<IdleItem> = emptyList(), val refresh: RefreshBlock? = null)

// ---- Slideshow photos ----

@Serializable
data class CropDto(val x: Int = 0, val y: Int = 0, val width: Int, val height: Int? = null)

@Serializable
data class SlideshowPhotoDto(
    val id: String,
    /** 3840×2160 JPEG. Private link that stops working at [urlsExpireAt]. */
    @SerialName("slide_url") val slideUrl: String,
    @SerialName("thumb_url") val thumbUrl: String,
    @SerialName("original_url") val originalUrl: String? = null,
    @SerialName("urls_expire_at") val urlsExpireAt: String? = null,
    @SerialName("original_width") val originalWidth: Int? = null,
    @SerialName("original_height") val originalHeight: Int? = null,
    val crop: CropDto? = null,
    @SerialName("uploaded_by") val uploadedBy: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    /** API 1.7.0: where a calendar can sit on the slide without covering faces or the subject. */
    @SerialName("calendar_area") val calendarArea: CalendarAreaDto? = null,
)

@Serializable
data class AreaFraction(val x: Float, val y: Float, val width: Float, val height: Float)

@Serializable
data class CalendarAreaDto(
    /** ai | default */
    val source: String? = null,
    val pending: Boolean = false,
    val fraction: AreaFraction? = null,
)

@Serializable
data class RecropRequest(val crop: CropDto)
