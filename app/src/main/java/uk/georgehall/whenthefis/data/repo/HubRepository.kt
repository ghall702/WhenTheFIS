package uk.georgehall.whenthefis.data.repo

import uk.georgehall.whenthefis.domain.withoutDuplicateEither
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.local.HubDao
import uk.georgehall.whenthefis.data.local.MetaEntity
import uk.georgehall.whenthefis.data.local.PendingOpEntity
import uk.georgehall.whenthefis.data.local.TaskEntity
import uk.georgehall.whenthefis.data.remote.ApiException
import uk.georgehall.whenthefis.data.remote.CompleteRequest
import uk.georgehall.whenthefis.data.remote.CopilotMessage
import uk.georgehall.whenthefis.data.remote.CopilotRequest
import uk.georgehall.whenthefis.data.remote.CopilotResponse
import uk.georgehall.whenthefis.data.remote.HubApi
import uk.georgehall.whenthefis.data.remote.ProfileDto
import uk.georgehall.whenthefis.data.remote.SnoozeRequest
import uk.georgehall.whenthefis.data.remote.TaskDto
import uk.georgehall.whenthefis.data.remote.TodayDto
import uk.georgehall.whenthefis.data.remote.TransferRequest
import uk.georgehall.whenthefis.data.remote.apiCall
import uk.georgehall.whenthefis.domain.Board
import uk.georgehall.whenthefis.domain.Category
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.domain.TaskDraft
import uk.georgehall.whenthefis.domain.toBoard
import uk.georgehall.whenthefis.domain.toDomain
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-first access to the household board. Screens observe Room; network calls refresh it.
 * Ticks are applied locally first, queued in the outbox and replayed with their idempotency key.
 */
@Singleton
class HubRepository @Inject constructor(
    private val api: HubApi,
    private val dao: HubDao,
    private val store: SessionStore,
    private val json: Json,
) {
    // ---------- Observing ----------
    fun observeBoard(date: String): Flow<Board> = dao.observeBoard(date).map { it.toBoard(date) }

    fun observeRange(from: String, to: String): Flow<Map<String, List<Slot>>> =
        dao.observeRange(from, to).map { rows -> rows.groupBy({ it.boardDate }, { it.toDomain() }).mapValues { it.value.withoutDuplicateEither() } }

    fun observePeople(): Flow<List<Person>> = dao.observePeople().map { l -> l.map { it.toDomain() } }
    /** Empty when the server has categories switched off, so no screen offers or shows them. */
    fun observeCategories(): Flow<List<Category>> = dao.observeCategories().map { l -> if (uk.georgehall.whenthefis.core.ServerFlags.categories) l.map { it.toDomain() } else emptyList() }
    fun observeTasks(): Flow<List<TaskEntity>> = dao.observeTasks()
    fun observeTask(id: String): Flow<TaskEntity?> = dao.observeTask(id)
    fun observePendingCount(): Flow<Int> = dao.observePendingCount()
    fun observeUnread(): Flow<Int> = dao.observeMeta(META_UNREAD).map { it?.toIntOrNull() ?: 0 }
    fun observeMe(): Flow<ProfileDto?> = dao.observeMeta(META_ME).map { s -> s?.let { runCatching { json.decodeFromString(ProfileDto.serializer(), it) }.getOrNull() } }
    fun observeLastSync(): Flow<Long?> = dao.observeMeta(META_LAST_SYNC).map { it?.toLongOrNull() }
    fun observeSummary(): Flow<uk.georgehall.whenthefis.data.remote.TodaySummaryDto?> =
        dao.observeMeta(META_SUMMARY).map { s -> s?.let { runCatching { json.decodeFromString(uk.georgehall.whenthefis.data.remote.TodaySummaryDto.serializer(), it) }.getOrNull() } }
    suspend fun summary(): uk.georgehall.whenthefis.data.remote.TodaySummaryDto? = observeSummary().first()

    // ---------- Refreshing ----------
    /** Hydrates the whole cache: people, categories, tasks, the board for [date], unread count. */
    suspend fun bootstrap(date: String = UkTime.todayIso()): Result<Unit> = apiCall {
        flushOutbox()
        val b = api.bootstrap(date).data
        dao.replaceReference(
            // Shared accounts (the kitchen display) are never assignees or columns.
            b.people.filter { it.inHousehold }.mapIndexed { i, p -> p.toEntity(i) },
            b.categories.map { it.toEntity() },
            b.tasks.map { it.toEntity() },
        )
        saveBoard(b.today)
        // Shared screens show the kitchen view: private items are hidden there by design.
        if (store.isKiosk) runCatching { saveBoard(api.today(date, kitchen = true).data) }
        dao.putMeta(MetaEntity(META_UNREAD, b.unreadNotifications.toString()))
        b.me.profile?.let {
            dao.putMeta(MetaEntity(META_ME, json.encodeToString(ProfileDto.serializer(), it)))
            store.kioskAccount = !it.inHousehold
        }
        dao.putMeta(MetaEntity(META_LAST_SYNC, System.currentTimeMillis().toString()))
        dao.pruneBefore(UkTime.today().minusDays(45).toString())
    }

    suspend fun refreshBoard(date: String): Result<Unit> = apiCall {
        flushOutbox()
        saveBoard(api.today(date, kitchen = store.isKiosk.takeIf { it }).data)
    }

    suspend fun refreshRange(from: String, to: String): Result<Unit> = apiCall {
        flushOutbox()
        val days = api.range(from, to).data
        dao.replaceRange(days.associate { d -> d.date to d.items.mapIndexed { i, s -> s.toEntity(d.date, "today", i) } })
    }

    /** Like [refreshRange] for any length: the server allows 92 days a request, so longer spans go in pieces. */
    suspend fun refreshLongRange(from: java.time.LocalDate, to: java.time.LocalDate): Result<Unit> {
        var start = from
        while (!start.isAfter(to)) {
            val end = minOf(start.plusDays(91), to)
            refreshRange(start.toString(), end.toString()).onFailure { return Result.failure(it) }
            start = end.plusDays(1)
        }
        return Result.success(Unit)
    }

    private suspend fun saveBoard(t: TodayDto) {
        // Keep local ticks that haven't synced yet: don't let a stale server copy flip them back.
        val pending = dao.pendingOps().filter { it.type == "complete" || it.type == "undo" }
        fun patch(s: uk.georgehall.whenthefis.data.local.SlotEntity): uk.georgehall.whenthefis.data.local.SlotEntity {
            val op = pending.lastOrNull { it.taskId == s.taskId && it.dueDate == s.dueDate && (it.profileId == null || it.profileId == s.ownerId) } ?: return s
            val done = op.type == "complete"
            return s.copy(completed = done, pending = true, status = if (done) "done" else s.status.takeIf { it != "done" } ?: "todo")
        }
        val rows = t.today.mapIndexed { i, s -> patch(s.toEntity(t.date, "today", i)) } +
            t.overdue.mapIndexed { i, s -> patch(s.toEntity(t.date, "overdue", i)) } +
            t.upcoming.mapIndexed { i, s -> patch(s.toEntity(t.date, "upcoming", i)) }
        dao.replaceBoard(t.date, listOf("today", "overdue", "upcoming"), rows)
        // Counts come from the server (after its filter); kept for today's board.
        if (t.summary != null && t.date == UkTime.todayIso()) dao.putMeta(MetaEntity(META_SUMMARY, json.encodeToString(uk.georgehall.whenthefis.data.remote.TodaySummaryDto.serializer(), t.summary)))
    }

    // ---------- Ticks (optimistic + outbox) ----------
    /** Ticks or unticks a slot locally at once; the network call happens in [flushOutbox]. */
    suspend fun setDone(taskId: String, dueDate: String, profileId: String?, done: Boolean, completedBy: String? = null, completedByName: String? = null) {
        dao.markSlot(taskId, dueDate, profileId, done, fallbackStatus = if (dueDate < UkTime.todayIso()) "overdue" else "todo", completedByName = completedByName)
        val last = dao.lastTickOp(taskId, dueDate, profileId)
        if (last != null && last.type == (if (done) "undo" else "complete")) {
            dao.removeOp(last.id) // tick + untick before syncing cancel out
        } else {
            dao.enqueue(PendingOpEntity(type = if (done) "complete" else "undo", taskId = taskId, dueDate = dueDate, profileId = profileId, completedBy = if (done) completedBy else null, idempotencyKey = UUID.randomUUID().toString()))
        }
    }

    suspend fun enqueueSnooze(taskId: String, dueDate: String, profileId: String?, minutes: Int = 15) {
        dao.enqueue(PendingOpEntity(type = "snooze:$minutes", taskId = taskId, dueDate = dueDate, profileId = profileId, idempotencyKey = UUID.randomUUID().toString()))
    }

    /**
     * Sends queued writes in order. Returns true when the queue is empty; false when it stopped on a
     * transient failure (offline / 5xx), so a worker can retry later. Rejected ops (4xx) are dropped.
     */
    suspend fun flushOutbox(): Boolean {
        if (store.current == null) return true
        for (op in dao.pendingOps()) {
            val r = apiCall {
                val body = CompleteRequest(op.dueDate, op.profileId, op.completedBy.takeIf { op.type == "complete" })
                when {
                    op.type == "complete" -> api.complete(op.taskId, body, op.idempotencyKey)
                    op.type == "undo" -> api.undo(op.taskId, body, op.idempotencyKey)
                    op.type.startsWith("snooze") -> api.snooze(SnoozeRequest(op.taskId, op.dueDate, op.profileId, op.type.substringAfter(':', "15").toIntOrNull() ?: 15), op.idempotencyKey)
                    else -> Unit
                }
            }
            val err = r.exceptionOrNull() as? ApiException
            if (err != null && err.isTransient) { dao.bumpOp(op.id); return false }
            dao.removeOp(op.id)
        }
        return true
    }

    // ---------- Tasks ----------
    suspend fun task(id: String): Result<TaskDto> = apiCall {
        api.task(id).data.also { dao.upsertTask(it.toEntity()) }
    }

    /**
     * Creates a task, or PATCHes only what changed since [original] (the task as it was loaded).
     * Nothing changed → no request at all.
     */
    /** Active look-alikes for a new task (same wording, person and day). Empty when the server can't say. */
    suspend fun similarTasks(draft: TaskDraft): List<uk.georgehall.whenthefis.data.remote.SimilarTaskDto> =
        if (!store.feature("similar_tasks", false)) emptyList()
        else apiCall { api.similarTasks(draft.title.trim(), draft.assigneeType, draft.assigneeId.takeIf { draft.assigneeType == "person" }, draft.startDate).data }.getOrDefault(emptyList())

    /** [idempotencyKey]: made once when the form opens, so a retry or double tap can't create two. */
    suspend fun saveTask(draft: TaskDraft, original: TaskDraft? = null, idempotencyKey: String = UUID.randomUUID().toString()): Result<TaskDto?> = apiCall {
        val t = if (draft.id == null) api.createTask(draft.toJson(), idempotencyKey).data
        else {
            val patch: JsonObject = if (original != null) draft.toPatch(original) else draft.toJson()
            if (patch.isEmpty()) return@apiCall null
            api.updateTask(draft.id, patch).data
        }
        // The create/patch response has no steps or next_due; fetch the full record.
        val full = runCatching { api.task(t.id).data }.getOrDefault(t)
        dao.upsertTask(full.toEntity())
        // Keep what the create said about look-alikes (the full record doesn't carry it).
        full.copy(similarTasks = t.similarTasks)
    }

    suspend fun setArchived(id: String, archived: Boolean): Result<Unit> = apiCall {
        api.updateTask(id, kotlinx.serialization.json.buildJsonObject { put("archived", kotlinx.serialization.json.JsonPrimitive(archived)) })
        dao.task(id)?.let { dao.upsertTask(it.copy(archived = archived)) }
        if (archived) dao.deleteSlotsForTask(id)
    }

    /** Permanent delete (history too). A 404 means it's already gone, so tidy up locally either way. */
    suspend fun deleteTask(id: String): Result<Unit> {
        val r = apiCall { api.deleteTask(id); Unit }
        val gone = r.isSuccess || (r.exceptionOrNull() as? uk.georgehall.whenthefis.data.remote.ApiException)?.let { it.code == "not_found" || it.status == 404 } == true
        if (gone) { dao.deleteTask(id); dao.deleteSlotsForTask(id); return Result.success(Unit) }
        return r
    }

    suspend fun transfer(taskId: String, toId: String, fromDate: String?, untilDate: String?, permanent: Boolean): Result<Unit> = apiCall {
        api.transfer(taskId, TransferRequest(toId, fromDate, if (permanent) null else untilDate, permanent.takeIf { it }), UUID.randomUUID().toString())
        Unit
    }

    suspend fun cancelTransfer(id: String): Result<Unit> = apiCall { api.deleteTransfer(id); Unit }

    // ---------- Copilot ----------
    suspend fun askCopilot(messages: List<CopilotMessage>): Result<CopilotResponse> = apiCall {
        api.copilot(CopilotRequest(messages.takeLast(40)), UUID.randomUUID().toString()).data
    }

    suspend fun setUnread(n: Int) = dao.putMeta(MetaEntity(META_UNREAD, n.toString()))
    suspend fun wipe() = dao.wipe()

    companion object {
        const val META_UNREAD = "unread"
        const val META_ME = "me"
        const val META_LAST_SYNC = "last_sync"
        const val META_SUMMARY = "summary"
    }
}

