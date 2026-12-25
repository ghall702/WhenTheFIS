package uk.georgehall.whenthefis.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A cached checklist slot. section = today | overdue | upcoming, for the board of [boardDate]. */
@Entity(tableName = "slots", primaryKeys = ["boardDate", "section", "key"], indices = [Index("taskId"), Index("boardDate")])
data class SlotEntity(
    val boardDate: String,
    val section: String,
    val key: String,
    val position: Int,
    val taskId: String,
    val title: String,
    val dueDate: String,
    val dueTime: String?,
    val kind: String,
    val notes: String?,
    val column: String,
    val ownerId: String?,
    val owner: String?,
    val ownerColour: String?,
    val assigneeType: String,
    val categoryId: String?,
    val categoryName: String?,
    val categoryColour: String?,
    val waitingOn: String?,
    val steps: List<String>,
    val recurrenceText: String?,
    val status: String,
    val statusLabel: String?,
    val completed: Boolean,
    val completedBy: String?,
    /** True while a local tick/untick has not reached the server yet. */
    val pending: Boolean = false,
    /** A Good Stuff plan: something to look forward to, never a chore to tick. */
    val isGoodStuff: Boolean = false,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String?,
    val categoryId: String?,
    val assigneeType: String,
    val assigneeId: String?,
    val waitingOnId: String?,
    val recurrenceJson: String,
    val recurrenceText: String?,
    val startDate: String,
    val dueTime: String?,
    val endDate: String?,
    val reminderMinutes: Int?,
    val kind: String,
    val archived: Boolean,
    val steps: List<String>,
    val nextDue: String?,
    /** JSON array of reminder offsets, or null for "use my notification settings". */
    val reminderOffsets: String? = null,
    val pauseFrom: String? = null,
    val pauseUntil: String? = null,
    val isGoodStuff: Boolean = false,
    val displayOnIdle: Boolean = false,
    val reminderRepeatMinutes: Int? = null,
    val isComplete: Boolean = false,
    val willRemind: Boolean? = null,
    val reminderText: String? = null,
)

@Entity(tableName = "people")
data class PersonEntity(@PrimaryKey val id: String, val displayName: String, val colour: String, val sort: Int)

@Entity(tableName = "categories")
data class CategoryEntity(@PrimaryKey val id: String, val name: String, val colour: String, val isPrivate: Boolean, val sort: Int)

/** A write waiting to reach the server (offline-first outbox). Replayed in order with its idempotency key. */
@Entity(tableName = "pending_ops")
data class PendingOpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // complete | undo | snooze
    val taskId: String,
    val dueDate: String,
    val profileId: String?,
    /** For complete: the household person who actually did it (kitchen display). */
    val completedBy: String? = null,
    val idempotencyKey: String,
    val createdAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
)

@Entity(tableName = "meta")
data class MetaEntity(@PrimaryKey val key: String, val value: String)
