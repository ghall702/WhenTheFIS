package uk.georgehall.whenthefis.domain

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Editable form of a responsibility, serialised to the API's TaskInput. */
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
    val reminderMinutes: Int? = null,
    val kind: String = "task",
    val steps: List<String> = emptyList(),
) {
    val isValid get() = title.isNotBlank() && (assigneeType != "person" || assigneeId != null) &&
        (recurrence.type != "weekdays" || recurrence.days.isNotEmpty())

    /** Explicit nulls so that clearing a field in the editor clears it on the server too. */
    fun toJson(): JsonObject = buildJsonObject {
        put("title", title.trim())
        put("notes", notes.trim().ifEmpty { null })
        put("category_id", categoryId)
        put("assignee_type", assigneeType)
        put("assignee_id", if (assigneeType == "person") assigneeId else null)
        put("waiting_on_id", waitingOnId)
        putJsonObject("recurrence") {
            put("type", recurrence.type)
            if (recurrence.type == "weekdays") putJsonArray("days") { recurrence.days.sorted().forEach { add(JsonPrimitive(it)) } }
            if (recurrence.type == "custom") { put("interval", recurrence.interval); put("unit", recurrence.unit) }
        }
        put("start_date", startDate)
        put("due_time", dueTime)
        put("end_date", if (recurrence.type == "none") null else endDate)
        put("reminder_minutes", if (dueTime == null) null else reminderMinutes)
        put("kind", kind)
        put("steps", JsonArray(steps.map { it.trim() }.filter { it.isNotEmpty() }.map { JsonPrimitive(it) }))
    }
}

