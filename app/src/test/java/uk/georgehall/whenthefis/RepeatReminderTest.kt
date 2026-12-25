package uk.georgehall.whenthefis

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.georgehall.whenthefis.domain.TaskDraft
import uk.georgehall.whenthefis.push.PushPayload

class RepeatReminderTest {
    private val task = TaskDraft(id = "t1", title = "Take tablets", startDate = "2026-12-26", dueTime = "09:00")

    @Test fun repeatIsSentOnlyWhenChanged() {
        assertTrue(task.toPatch(task).isEmpty())
        assertEquals(JsonObject(mapOf("reminder_repeat_minutes" to JsonPrimitive(120))), task.copy(reminderRepeatMinutes = 120).toPatch(task))
        val on = task.copy(reminderRepeatMinutes = 60)
        assertEquals(JsonObject(mapOf("reminder_repeat_minutes" to JsonNull)), task.toPatch(on))
        assertEquals(JsonPrimitive(180), task.copy(id = null, reminderRepeatMinutes = 180).toJson()["reminder_repeat_minutes"])
        assertNull(task.copy(id = null).toJson()["reminder_repeat_minutes"])
    }

    @Test fun nudgesCarryTheirExpiry() {
        val p = PushPayload.from(mapOf("type" to "reminder_repeat", "title" to "Still to do", "task_id" to "t1", "due_date" to "2026-12-26", "expires_in" to "3600"))
        assertTrue(p.repeat); assertTrue(p.isTaskReminder); assertEquals(3600L, p.expiresIn)
        val plain = PushPayload.from(mapOf("type" to "reminder", "title" to "Bins"))
        assertFalse(plain.repeat); assertNull(plain.expiresIn)
        val flagged = PushPayload.from(mapOf("type" to "reminder", "repeat" to "true", "title" to "Bins", "expires_at" to java.time.Instant.now().plusSeconds(1800).toString()))
        assertTrue(flagged.repeat); assertTrue(flagged.expiresIn!! in 1790..1800)
    }
}
