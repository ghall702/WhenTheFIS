package uk.georgehall.whenthefis.data.repo

import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import uk.georgehall.whenthefis.data.local.CategoryEntity
import uk.georgehall.whenthefis.data.local.PersonEntity
import uk.georgehall.whenthefis.data.local.SlotEntity
import uk.georgehall.whenthefis.data.local.TaskEntity
import uk.georgehall.whenthefis.data.remote.CategoryDto
import uk.georgehall.whenthefis.data.remote.PersonDto
import uk.georgehall.whenthefis.data.remote.RecurrenceDto
import uk.georgehall.whenthefis.data.remote.SlotDto
import uk.georgehall.whenthefis.data.remote.TaskDto
import uk.georgehall.whenthefis.domain.Recurrence

private val json = Json { ignoreUnknownKeys = true }

fun SlotDto.toEntity(boardDate: String, section: String, position: Int) = SlotEntity(
    boardDate = boardDate, section = section, key = key, position = position, taskId = taskId, title = title,
    dueDate = dueDate, dueTime = dueTime, kind = kind, notes = notes, column = column, ownerId = ownerId, owner = owner,
    ownerColour = ownerColour, assigneeType = assigneeType, categoryId = categoryId, categoryName = categoryName,
    categoryColour = categoryColour, waitingOn = waitingOn, steps = steps, recurrenceText = recurrenceText,
    status = status, statusLabel = statusLabel, completed = completed, completedBy = completedBy,
    isGoodStuff = isGoodStuff && kind == "appointment",
)

fun PersonDto.toEntity(sort: Int) = PersonEntity(id, displayName, colour, sort)

private val intList = kotlinx.serialization.builtins.ListSerializer(Int.serializer())
fun encodeOffsets(l: List<Int>?): String? = l?.let { json.encodeToString(intList, it) }
fun TaskEntity.offsets(): List<Int>? = reminderOffsets?.let { runCatching { json.decodeFromString(intList, it) }.getOrNull() }
fun CategoryDto.toEntity() = CategoryEntity(id, name, colour, isPrivate, sort)

fun TaskDto.toEntity() = TaskEntity(
    id = id, title = title, notes = notes, categoryId = categoryId, assigneeType = assigneeType, assigneeId = assigneeId,
    waitingOnId = waitingOnId, recurrenceJson = json.encodeToString(RecurrenceDto.serializer(), recurrence),
    recurrenceText = recurrenceText ?: recurrence.toDomain().describe(), startDate = startDate, dueTime = dueTime,
    endDate = endDate, reminderMinutes = reminderMinutes, kind = kind, archived = archived,
    steps = steps.sortedBy { it.sort }.map { it.title }, nextDue = nextDue,
    // Older servers only send reminder_minutes: that means a single "N minutes before".
    reminderOffsets = encodeOffsets(reminderOffsets ?: reminderMinutes?.let { listOf(-it) }),
    pauseFrom = pauseFrom, pauseUntil = pauseUntil,
    isGoodStuff = isGoodStuff && kind == "appointment", displayOnIdle = displayOnIdle && isGoodStuff,
    reminderRepeatMinutes = reminderRepeatMinutes?.takeIf { it > 0 },
    isComplete = isComplete && recurrence.type == "none",
    willRemind = willRemind, reminderText = reminderText,
)

fun RecurrenceDto.toDomain() = Recurrence(type, days.orEmpty(), interval ?: 1, unit ?: "week")

fun TaskEntity.recurrence(): Recurrence =
    runCatching { json.decodeFromString(RecurrenceDto.serializer(), recurrenceJson).toDomain() }.getOrDefault(Recurrence())
