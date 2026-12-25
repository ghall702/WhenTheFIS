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

class CopilotResponseTest {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private fun parse(s: String) = json.decodeFromString<uk.georgehall.whenthefis.data.remote.CopilotResponse>(s)

    @Test fun changedAcceptsEveryShape() {
        assertFalse(parse("""{"text":"Hi Joanne! How can I help today?","changed":[]}""").changed)
        assertTrue(parse("""{"text":"Done","changed":[{"task_id":"t1"}]}""").changed)
        assertTrue(parse("""{"text":"Done","changed":true}""").changed)
        assertFalse(parse("""{"text":"Hi","changed":false}""").changed)
        assertFalse(parse("""{"text":"Hi"}""").changed)
    }
}

class DigestPayloadTest {
    @Test fun readsLinesAndTag() {
        val p = PushPayload.from(mapOf(
            "type" to "digest", "title" to "✨ Rise and shine, it's 10am ✨", "body" to "🦋 Today, you need to: 🦋",
            "tag" to "digest:p1", "expires_in" to "4200", "lines" to """["Wash up","• Take tablets · 12:00","Bins"]""",
        ))
        assertEquals(listOf("Wash up", "Take tablets · 12:00", "Bins"), p.lines)
        assertEquals("digest:p1", p.tag); assertEquals(4200L, p.expiresIn)
        assertEquals(listOf("A", "B"), PushPayload.from(mapOf("title" to "x", "lines" to "* A\n* B")).lines)
    }
}

class DigestItemsTest {
    @Test fun itemsCarryTheirJob() {
        val p = PushPayload.from(mapOf("type" to "digest", "title" to "t",
            "items" to """[{"task_id":"t1","due_date":"2026-12-26","text":"Wash up · 16:00"},{"task_id":null,"text":"Bins"}]"""))
        assertTrue(p.isDigest)
        assertEquals(listOf("t1", null), p.items.map { it.taskId })
        assertEquals("Wash up · 16:00", p.items[0].text)
    }
}
