package uk.georgehall.whenthefis.data.repo

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import uk.georgehall.whenthefis.core.Crop
import uk.georgehall.whenthefis.data.remote.ApiException
import uk.georgehall.whenthefis.data.remote.CropDto
import uk.georgehall.whenthefis.data.remote.GoodStuffCapabilities
import uk.georgehall.whenthefis.data.remote.GoodStuffHomeDto
import uk.georgehall.whenthefis.data.remote.HubApi
import uk.georgehall.whenthefis.data.remote.IdeaDto
import uk.georgehall.whenthefis.data.remote.IdeaRequest
import uk.georgehall.whenthefis.data.remote.IdleDto
import uk.georgehall.whenthefis.data.remote.MemoryDto
import uk.georgehall.whenthefis.data.remote.MemoryNoteRequest
import uk.georgehall.whenthefis.data.remote.OccurrencePage
import uk.georgehall.whenthefis.data.remote.RecropRequest
import uk.georgehall.whenthefis.data.remote.ScheduleIdeaRequest
import uk.georgehall.whenthefis.data.remote.ScheduleIdeaResponse
import uk.georgehall.whenthefis.data.remote.SlideshowPhotoDto
import uk.georgehall.whenthefis.data.remote.apiCall
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Good Stuff and the slideshow library. Nothing here is cached on disk: photo links are private and expire,
 * so every screen fetches fresh. [changes] fires when a push says something changed, so open screens refetch.
 */
@Singleton
class GoodStuffRepository @Inject constructor(private val api: HubApi, private val hub: HubRepository) {
    private val _caps = MutableStateFlow<GoodStuffCapabilities?>(null)
    /** null until known; a server without The Good Stuff (404) counts as everything off. */
    val capabilities: StateFlow<GoodStuffCapabilities?> = _caps

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val changes: SharedFlow<Unit> = _changes
    fun notifyChanged() { _changes.tryEmit(Unit) }

    suspend fun loadCapabilities(): GoodStuffCapabilities? {
        val r = apiCall { api.goodStuffCapabilities().data }
        r.onSuccess { _caps.value = it }
        r.onFailure { e -> if ((e as? ApiException)?.let { it.status == 404 || it.code == "not_found" } == true) _caps.value = GoodStuffCapabilities() }
        return _caps.value
    }

    suspend fun home(): Result<GoodStuffHomeDto> = apiCall { api.goodStuffHome().data }
    suspend fun upcoming(cursor: String? = null): Result<OccurrencePage> = apiCall { api.goodStuffUpcoming(30, cursor).data }
    suspend fun past(cursor: String? = null, includeHidden: Boolean = false): Result<OccurrencePage> =
        apiCall { api.goodStuffPast(30, cursor, includeHidden.takeIf { it }).data }
    suspend fun idle(): Result<IdleDto> = apiCall { api.goodStuffIdle().data }

    // ---- Ideas ----
    suspend fun ideas(state: String = "active"): Result<List<IdeaDto>> = apiCall { api.ideas(state).data }
    suspend fun createIdea(title: String, notes: String?): Result<IdeaDto> =
        apiCall { api.createIdea(IdeaRequest(title.trim(), notes?.trim()?.ifEmpty { null }), UUID.randomUUID().toString()).data }

    /** Edits title/notes; on a stale revision it refetches and reapplies the change once. */
    suspend fun updateIdea(idea: IdeaDto, title: String, notes: String?): Result<IdeaDto> = withStaleRetry(idea) { latest ->
        api.updateIdea(latest.id, buildJsonObject {
            put("title", JsonPrimitive(title.trim()))
            put("notes", notes?.trim()?.ifEmpty { null }?.let { JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
            put("expected_revision", JsonPrimitive(latest.revision))
        }).data
    }

    suspend fun archiveIdea(id: String): Result<IdeaDto> = apiCall { api.archiveIdea(id).data }
    suspend fun restoreIdea(id: String): Result<IdeaDto> = apiCall { api.restoreIdea(id).data }

    /** Safe to repeat (the server returns the same appointment); 409 conflict means the idea was archived. */
    suspend fun scheduleIdea(id: String, req: ScheduleIdeaRequest): Result<ScheduleIdeaResponse> =
        apiCall { api.scheduleIdea(id, req, UUID.randomUUID().toString()).data }.onSuccess { hub.bootstrap() }

    /** "Didn't happen": the appointment is archived (kept) and the idea goes back on the list. */
    suspend fun returnIdea(id: String): Result<Unit> = apiCall { api.returnIdea(id); Unit }.onSuccess { hub.bootstrap() }

    private suspend fun withStaleRetry(idea: IdeaDto, call: suspend (IdeaDto) -> IdeaDto): Result<IdeaDto> {
        val first = apiCall { call(idea) }
        if ((first.exceptionOrNull() as? ApiException)?.code != "stale_version") return first
        return apiCall {
            val latest = api.ideas("all").data.firstOrNull { it.id == idea.id } ?: throw ApiException("not_found", "That idea has gone.", 404)
            call(latest)
        }
    }

    // ---- Plans (appointments) ----
    /** Takes it out of The Good Stuff; the appointment itself stays. */
    suspend fun unfeature(appointmentId: String): Result<Unit> = apiCall {
        api.updateTask(appointmentId, buildJsonObject { put("is_good_stuff", JsonPrimitive(false)) }); Unit
    }.onSuccess { hub.task(appointmentId) }

    // ---- Happy memories ----
    suspend fun memory(appointmentId: String, date: String): Result<MemoryDto> = apiCall { api.memory(appointmentId, date).data }
    suspend fun saveNote(appointmentId: String, date: String, note: String?): Result<MemoryDto> =
        apiCall { api.saveMemory(appointmentId, date, MemoryNoteRequest(note?.trim()?.ifEmpty { null })).data }
    suspend fun hide(appointmentId: String, date: String): Result<Unit> = apiCall { api.hideMemory(appointmentId, date); Unit }
    suspend fun restore(appointmentId: String, date: String): Result<Unit> = apiCall { api.restoreMemory(appointmentId, date); Unit }
    /** Removes the note, the photo and the hidden marker. The plan is untouched. */
    suspend fun removeMemory(appointmentId: String, date: String): Result<Unit> = apiCall { api.deleteMemory(appointmentId, date); Unit }
    suspend fun uploadMemoryPhoto(appointmentId: String, date: String, jpeg: ByteArray): Result<MemoryDto> =
        apiCall { api.uploadMemoryPhoto(appointmentId, date, jpeg.toRequestBody(JPEG), UUID.randomUUID().toString()).data }
    suspend fun removeMemoryPhoto(appointmentId: String, date: String): Result<Unit> = apiCall { api.deleteMemoryPhoto(appointmentId, date); Unit }

    // ---- Slideshow ----
    suspend fun slideshow(): Result<List<SlideshowPhotoDto>> = apiCall { api.slideshowPhotos().data }
    suspend fun uploadSlide(jpeg: ByteArray, crop: Crop?): Result<SlideshowPhotoDto> =
        apiCall { api.uploadSlideshowPhoto(jpeg.toRequestBody(JPEG), crop?.x, crop?.y, crop?.width, UUID.randomUUID().toString()).data }
    suspend fun recrop(id: String, crop: Crop): Result<SlideshowPhotoDto> = apiCall { api.recropSlideshowPhoto(id, RecropRequest(CropDto(crop.x, crop.y, crop.width))).data }
    suspend fun deleteSlide(id: String): Result<Unit> = apiCall { api.deleteSlideshowPhoto(id); Unit }

    private companion object { val JPEG = "image/jpeg".toMediaType() }
}

/** Days-until in words, the way people say it. */
fun countdown(days: Int): String = when {
    days <= 0 -> "Today"
    days == 1 -> "Tomorrow"
    days < 14 -> "In $days days"
    days < 60 -> "In ${days / 7} weeks"
    else -> "In ${days / 30} months"
}
