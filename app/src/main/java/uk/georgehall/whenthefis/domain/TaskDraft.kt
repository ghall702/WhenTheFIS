package uk.georgehall.whenthefis.domain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Editable form of a responsibility.
 *
 * [reminderOffsets]: minutes relative to the due time (-60 = 1 hour before, 0 = at the time, 15 = 15 minutes
 * after). null = use the person's default times from the website; empty = no reminders.
 */
data class TaskDraft(
    val id: String? = null,
    val title: String = "",
    val notes: String = "",
    val categoryId: String? = null,
    val assigneeType: String = "person",
    val assigneeId: String? = null,
    val waitingOnId: String? = null,
    val recurrence: Recurrence = Recurrence(),
    val startDate: String,
    val dueTime: String? = null,
    val endDate: String? = null,
    val reminderOffsets: List<Int>? = null,
    /** Keep reminding until it's done: 60, 120 or 180 minutes between nudges; null = off. */
    val reminderRepeatMinutes: Int? = null,
    val kind: String = "task",
    val steps: List<String> = emptyList(),
    val pauseFrom: String? = null,
    val pauseUntil: String? = null,
    /** Good Stuff: only for appointments. [displayOnIdle] needs [isGoodStuff]. */
    val isGoodStuff: Boolean = false,
    val displayOnIdle: Boolean = false,
) {
    val isValid get() = title.isNotBlank() && (assigneeType != "person" || assigneeId != null) &&
        (recurrence.type != "weekdays" || recurrence.days.isNotEmpty())

    // ---- Normalised values, exactly as they would be sent ----
    private val nTitle get() = title.trim()
    private val nNotes get() = notes.trim().ifEmpty { null }
    private val nAssigneeId get() = if (assigneeType == "person") assigneeId else null
    private val nEndDate get() = if (recurrence.type == "none") null else endDate
    private val nSteps get() = steps.map { it.trim() }.filter { it.isNotEmpty() }
    private val nOffsets get() = reminderOffsets?.distinct()?.sorted()

    private fun recurrenceJson(): JsonObject = buildJsonObject {
        put("type", recurrence.type)
        if (recurrence.type == "weekdays") putJsonArray("days") { recurrence.days.distinct().sorted().forEach { add(JsonPrimitive(it)) } }
        if (recurrence.type == "custom") { put("interval", recurrence.interval); put("unit", recurrence.unit) }
    }

    private fun offsetsJson() = nOffsets?.let { l -> JsonArray(l.map { JsonPrimitive(it) }) } ?: JsonNull

    /** Full body for POST /tasks (a new task). Explicit nulls; null reminder_offsets = the person's defaults. */
    fun toJson(): JsonObject = buildJsonObject {
        put("title", nTitle)
        put("notes", nNotes)
        // Categories are off on current servers: never send one unless it was actually chosen.
        categoryId?.let { put("category_id", it) }
        put("assignee_type", assigneeType)
        put("assignee_id", nAssigneeId)
        put("waiting_on_id", waitingOnId)
        put("recurrence", recurrenceJson())
        put("start_date", startDate)
        put("due_time", dueTime)
        put("end_date", nEndDate)
        put("reminder_offsets", offsetsJson())
        // Only meaningful with a due time (that's when the first reminder fires).
        reminderRepeatMinutes?.takeIf { dueTime != null }?.let { put("reminder_repeat_minutes", it) }
        put("kind", kind)
        put("steps", JsonArray(nSteps.map { JsonPrimitive(it) }))
        if (pauseFrom != null) put("pause_from", pauseFrom)
        if (pauseUntil != null) put("pause_until", pauseUntil)
        if (kind == "appointment" && isGoodStuff) {
            put("is_good_stuff", true)
            put("display_on_idle", displayOnIdle)
        }
    }

    private val nGood get() = kind == "appointment" && isGoodStuff
    private val nIdle get() = nGood && displayOnIdle

    /**
     * Body for PATCH /tasks/{id}: only the fields that differ from [original] (the task as loaded).
     * The server keeps every omitted field, so an untouched repeat or assignee is never reset.
     * A cleared optional value is sent as an explicit null.
     */
    fun toPatch(original: TaskDraft): JsonObject = buildJsonObject {
        if (nTitle != original.nTitle) put("title", nTitle)
        if (nNotes != original.nNotes) put("notes", nNotes)
        if (categoryId != original.categoryId) put("category_id", categoryId)
        if (assigneeType != original.assigneeType) {
            put("assignee_type", assigneeType)
            put("assignee_id", nAssigneeId)
        } else if (nAssigneeId != original.nAssigneeId) put("assignee_id", nAssigneeId)
        if (waitingOnId != original.waitingOnId) put("waiting_on_id", waitingOnId)
        if (recurrenceJson() != original.recurrenceJson()) put("recurrence", recurrenceJson())
        if (startDate != original.startDate) put("start_date", startDate)
        if (dueTime != original.dueTime) put("due_time", dueTime)
        if (nEndDate != original.nEndDate) put("end_date", nEndDate)
        if (nOffsets != original.nOffsets) put("reminder_offsets", offsetsJson())
        if (reminderRepeatMinutes != original.reminderRepeatMinutes) put("reminder_repeat_minutes", reminderRepeatMinutes?.let { JsonPrimitive(it) } ?: JsonNull)
        if (kind != original.kind) put("kind", kind)
        if (nSteps != original.nSteps) put("steps", JsonArray(nSteps.map { JsonPrimitive(it) }))
        if (pauseFrom != original.pauseFrom) put("pause_from", pauseFrom)
        if (pauseUntil != original.pauseUntil) put("pause_until", pauseUntil)
        // Leaving appointments clears both flags on the server by itself, so only send them for appointments.
        if (kind == "appointment") {
            if (nGood != original.nGood) put("is_good_stuff", nGood)
            if (nIdle != original.nIdle) put("display_on_idle", nIdle)
        }
    }

    companion object {
        const val MAX_REMINDERS = 10
        const val MAX_OFFSET = 10080 // 7 days, either side

        /** "At the time", "15 min before", "1 hour after", "2 days before". */
        fun describeOffset(minutes: Int): String {
            if (minutes == 0) return "At the time"
            val m = kotlin.math.abs(minutes)
            val (n, unit) = when {
                m % 1440 == 0 -> m / 1440 to "day"
                m % 60 == 0 -> m / 60 to "hour"
                else -> m to "min"
            }
            val label = if (unit == "min") "$n min" else "$n $unit${if (n == 1) "" else "s"}"
            return "$label ${if (minutes < 0) "before" else "after"}"
        }
    }
}
