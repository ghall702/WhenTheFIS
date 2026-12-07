package uk.georgehall.whenthefis

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.georgehall.whenthefis.data.local.SlotEntity
import uk.georgehall.whenthefis.data.remote.CompleteRequest
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.PersonFilter
import uk.georgehall.whenthefis.domain.Recurrence
import uk.georgehall.whenthefis.domain.TaskDraft
import uk.georgehall.whenthefis.domain.filtered
import uk.georgehall.whenthefis.domain.toBoard
import uk.georgehall.whenthefis.push.Notifier
import uk.georgehall.whenthefis.push.PushPayload
import uk.georgehall.whenthefis.ui.components.TickDecision
import uk.georgehall.whenthefis.ui.components.decideTick

/** Acceptance rules from the 1.2/1.3 server update, at the repository / view-model logic level. */
class ServerContractUpdateTest {
    // Same settings as the app's Json (AppModule): explicitNulls = false must not drop nulls inside a JsonObject.
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    private val weekdayTask = TaskDraft(
        id = "t1", title = "Check milk", assigneeType = "person", assigneeId = "joanne",
        recurrence = Recurrence("weekdays", listOf(1, 2, 3, 4, 5)), startDate = "2026-12-01", dueTime = "08:00",
        reminderOffsets = null, categoryId = "home",
    )

    @Test fun titleOnlyEditSendsOnlyTitle() {
        val patch = weekdayTask.copy(title = "Check milk, bread and household essentials").toPatch(weekdayTask)
        assertEquals(JsonObject(mapOf("title" to JsonPrimitive("Check milk, bread and household essentials"))), patch)
        assertEquals("""{"title":"Check milk, bread and household essentials"}""", json.encodeToString(JsonObject.serializer(), patch))
    }

    @Test fun unchangedEditSendsNothing() {
        assertTrue(weekdayTask.copy(title = " Check milk ").toPatch(weekdayTask).isEmpty())
    }

    @Test fun switchingToEitherKeepsRepeat() {
        val patch = weekdayTask.copy(assigneeType = "either").toPatch(weekdayTask)
        assertEquals(setOf("assignee_type", "assignee_id"), patch.keys)
        assertEquals(JsonNull, patch["assignee_id"])
        assertFalse("recurrence" in patch)
    }

    @Test fun switchingToDailySendsOnlyRecurrence() {
        val patch = weekdayTask.copy(recurrence = Recurrence("daily")).toPatch(weekdayTask)
        assertEquals(setOf("recurrence"), patch.keys)
        assertEquals("""{"recurrence":{"type":"daily"}}""", json.encodeToString(JsonObject.serializer(), patch))
    }

    @Test fun clearingAValueSendsExplicitNull() {
        val patch = weekdayTask.copy(dueTime = null, categoryId = null).toPatch(weekdayTask)
        val text = json.encodeToString(JsonObject.serializer(), patch)
        assertTrue(text, text.contains("\"due_time\":null"))
        assertTrue(text, text.contains("\"category_id\":null"))
        assertEquals(2, patch.size)
    }

    @Test fun reminderOffsetsNullEmptyAndCustom() {
        val none = weekdayTask.copy(reminderOffsets = emptyList()).toPatch(weekdayTask)
        assertEquals(JsonArray(emptyList()), none["reminder_offsets"])
        val custom = weekdayTask.copy(reminderOffsets = listOf(15, -60, 0)).toPatch(weekdayTask)
        assertEquals("[-60,0,15]", custom["reminder_offsets"].toString())
        val backToDefault = weekdayTask.toPatch(weekdayTask.copy(reminderOffsets = listOf(-15)))
        assertEquals(JsonNull, backToDefault["reminder_offsets"])
        assertFalse("reminder_minutes" in custom)
    }

    @Test fun newTaskSendsNullOffsetsForDefaults() {
        val body = TaskDraft(title = "New", assigneeId = "a", startDate = "2026-12-07").toJson()
        assertEquals(JsonNull, body["reminder_offsets"])
    }

    @Test fun offsetWording() {
        assertEquals("At the time", TaskDraft.describeOffset(0))
        assertEquals("1 hour before", TaskDraft.describeOffset(-60))
        assertEquals("15 min after", TaskDraft.describeOffset(15))
        assertEquals("2 days before", TaskDraft.describeOffset(-2880))
        assertEquals("90 min before", TaskDraft.describeOffset(-90))
    }

    @Test fun completeCarriesCompletedByAndUndoDoesNot() {
        val c = json.encodeToString(CompleteRequest.serializer(), CompleteRequest("2026-12-07", null, "joanne-uuid"))
        assertEquals("""{"due_date":"2026-12-07","completed_by":"joanne-uuid"}""", c)
        val u = json.encodeToString(CompleteRequest.serializer(), CompleteRequest("2026-12-07", null))
        assertEquals("""{"due_date":"2026-12-07"}""", u)
    }

    private fun slot(key: String, type: String, owner: String?, column: String, done: Boolean = false, taskId: String = "task-$key") = SlotEntity(
        boardDate = "2026-12-07", section = "today", key = key, position = 0, taskId = taskId, title = type,
        dueDate = "2026-12-07", dueTime = null, kind = "task", notes = null, column = column, ownerId = owner, owner = owner,
        ownerColour = null, assigneeType = type, categoryId = null, categoryName = null, categoryColour = null, waitingOn = null,
        steps = emptyList(), recurrenceText = null, status = if (done) "done" else "todo", statusLabel = null, completed = done, completedBy = null,
    )

    @Test fun eitherTaskAppearsOnceInSharedOnly() {
        // Even if a server sent the either occurrence under each person, it shows once, in Shared.
        val board = listOf(slot("a", "either", "eric", "eric", taskId = "t"), slot("b", "either", "joanne", "joanne", taskId = "t")).toBoard("2026-12-07")
        assertEquals(1, board.today.size)
        assertEquals("shared", board.today.single().column)
        assertTrue(board.filtered(PersonFilter.Of("eric"), "me").today.isEmpty())
        assertTrue(board.filtered(PersonFilter.Of("joanne"), "me").today.isEmpty())
        assertEquals(1, board.filtered(PersonFilter.Shared, "me").today.size)
    }

    @Test fun kitchenTickRules() {
        val board = listOf(
            slot("e", "either", null, "shared"), slot("p", "person", "eric", "eric"),
            slot("b", "both", "joanne", "joanne"), slot("d", "either", null, "shared", done = true),
        ).toBoard("2026-12-07")
        val by = board.today.associateBy { it.key }
        assertEquals(TickDecision.Ask, decideTick(by.getValue("e"), kiosk = true))
        assertEquals(TickDecision.Ask, decideTick(by.getValue("p"), kiosk = true))
        assertEquals("joanne", (decideTick(by.getValue("b"), kiosk = true) as TickDecision.For).person.id)
        assertEquals(TickDecision.Plain, decideTick(by.getValue("d"), kiosk = true)) // undo: no picker
        assertEquals(TickDecision.Plain, decideTick(by.getValue("e"), kiosk = false)) // ordinary phone
    }

    @Test fun pushChannelsAndUnknownTypes() {
        assertEquals("summaries", Notifier.channelFor("summaries"))
        assertEquals("activity", Notifier.channelFor("activity"))
        assertEquals("reminders", Notifier.channelFor(null))
        assertEquals("reminders", Notifier.channelFor("something_new"))
        val p = PushPayload.from(mapOf("type" to "brand_new_type", "title" to "Hi", "body" to "There", "payload_version" to "2", "web_url" to "https://x/y", "unknown" to "z"))
        assertEquals("Hi", p.title)
        assertFalse(p.isTaskReminder)
        assertEquals("https://x/y", p.webUrl)
        assertTrue(PushPayload.from(mapOf("type" to "x", "category" to "task_reminder")).isTaskReminder)
    }

    @Suppress("unused") private val unusedPerson = Person("a", "A", "slate")
}
