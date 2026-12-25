package uk.georgehall.whenthefis.domain

import uk.georgehall.whenthefis.data.local.CategoryEntity
import uk.georgehall.whenthefis.data.local.PersonEntity
import uk.georgehall.whenthefis.data.local.SlotEntity

enum class SlotStatus(val api: String) {
    Done("done"), Overdue("overdue"), DueSoon("due_soon"), Waiting("waiting"), Todo("todo"), NotDue("not_due");
    companion object { fun of(s: String) = entries.firstOrNull { it.api == s } ?: Todo }
}

data class Person(val id: String, val name: String, val colour: String)
data class Category(val id: String, val name: String, val colour: String, val isPrivate: Boolean)

data class Slot(
    val key: String,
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
    val status: SlotStatus,
    val completed: Boolean,
    val completedBy: String?,
    val pending: Boolean,
    /** A Good Stuff plan: shown to look forward to, never counted as a chore and never ticked. */
    val isGoodStuff: Boolean = false,
) {
    /** profile_id to send with complete/undo/snooze: only "both" tasks carry one. */
    val profileIdForApi: String? get() = if (assigneeType == "both") ownerId else null
}

data class Board(
    val date: String,
    val today: List<Slot> = emptyList(),
    val overdue: List<Slot> = emptyList(),
    val upcoming: List<Slot> = emptyList(),
) {
    /** Chores only: Good Stuff plans never count towards done / total. */
    val chores get() = today.filter { !it.isGoodStuff }
    val done get() = chores.count { it.completed }
    val total get() = chores.size
}

/** Checklist filter, mirroring the server's person=me | shared | <profile id>. */
sealed interface PersonFilter {
    data object Me : PersonFilter
    data object Shared : PersonFilter
    data object Everyone : PersonFilter
    data class Of(val id: String) : PersonFilter

    fun matches(s: Slot, me: String?): Boolean = when (this) {
        Everyone -> true
        // "Mine" always includes the household's shared jobs as well as my own.
        Me -> s.column == "shared" || s.ownerId == null || s.ownerId == me
        Shared -> s.column == "shared"
        is Of -> s.ownerId == id
    }

    val key: String get() = when (this) { Me -> "me"; Shared -> "shared"; Everyone -> "all"; is Of -> id }

    companion object {
        fun fromKey(k: String): PersonFilter = when (k) { "me" -> Me; "shared" -> Shared; "all" -> Everyone; else -> Of(k) }
    }
}

fun Board.filtered(f: PersonFilter, me: String?) = copy(
    today = today.filter { f.matches(it, me) },
    overdue = overdue.filter { f.matches(it, me) },
    upcoming = upcoming.filter { f.matches(it, me) },
)

/**
 * "Either" tasks belong to the household, not a person: they only ever sit in the Shared column, never under
 * someone's name, whatever owner the server attached.
 */
fun SlotEntity.toDomain(): Slot {
    val either = assigneeType == "either"
    // Old "both" tasks show under Household too, still with one tick box per person.
    val household = either || assigneeType == "both"
    val cats = uk.georgehall.whenthefis.core.ServerFlags.categories
    return Slot(
        key, taskId, title, dueDate, dueTime, kind, notes, if (household) "shared" else column, if (either) null else ownerId,
        if (either) null else owner, ownerColour, assigneeType,
        categoryId.takeIf { cats }, categoryName.takeIf { cats }, categoryColour.takeIf { cats }, waitingOn, steps, recurrenceText, SlotStatus.of(status), completed, completedBy, pending, isGoodStuff,
    )
}

/** One entry per "either" occurrence (it's done for everyone after one tick); other slots stay as they are. */
fun List<Slot>.withoutDuplicateEither(): List<Slot> =
    distinctBy { if (it.assigneeType == "either") "either|${it.taskId}|${it.dueDate}" else "slot|${it.key}" }

fun PersonEntity.toDomain() = Person(id, displayName, colour)
fun CategoryEntity.toDomain() = Category(id, name, colour, isPrivate)

fun List<SlotEntity>.toBoard(date: String): Board {
    val by = groupBy { it.section }
    return Board(
        date,
        by["today"].orEmpty().sortedBy { it.position }.map { it.toDomain() }.withoutDuplicateEither(),
        by["overdue"].orEmpty().sortedBy { it.position }.map { it.toDomain() }.withoutDuplicateEither(),
        by["upcoming"].orEmpty().sortedBy { it.position }.map { it.toDomain() }.withoutDuplicateEither(),
    )
}

/** Recurrence as the API understands it, with the UK-friendly labels shown in the editor. */
data class Recurrence(val type: String = "none", val days: List<Int> = emptyList(), val interval: Int = 1, val unit: String = "week") {
    fun describe(): String = when (type) {
        "none" -> "One-off"
        "daily" -> "Every day"
        "weekdays" -> if (days.isEmpty()) "Selected days" else days.sorted().joinToString(", ") { DAY_NAMES[it] }
        "weekly" -> "Weekly"
        "fortnightly" -> "Fortnightly"
        "monthly" -> "Monthly"
        "annual" -> "Every year"
        "custom" -> "Every $interval $unit${if (interval == 1) "" else "s"}"
        else -> type
    }
    companion object { val DAY_NAMES = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat") }
}

/** One choice in "Who": a person, or the Household (assignee_type "either", no id). */
data class AssigneeChoice(val label: String, val assigneeType: String, val assigneeId: String?, val colour: String? = null)

/**
 * Exactly the people from /people, then Household as /config describes it. "Both" only if the server still
 * allows it (1.10.0 doesn't); Either is never offered under that name.
 */
fun assigneeChoices(people: List<Person>, household: uk.georgehall.whenthefis.data.remote.HouseholdAssigneeDto?, allowBoth: Boolean): List<AssigneeChoice> {
    val h = household ?: uk.georgehall.whenthefis.data.remote.HouseholdAssigneeDto()
    return people.map { AssigneeChoice(it.name, "person", it.id, it.colour) } +
        AssigneeChoice(h.label.ifBlank { "Household" }, h.assigneeType, h.assigneeId) +
        listOfNotNull(AssigneeChoice("Everyone ticks", "both", null).takeIf { allowBoth })
}
