package uk.georgehall.whenthefis

import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.georgehall.whenthefis.core.ServerFlags
import uk.georgehall.whenthefis.core.featureFlag
import uk.georgehall.whenthefis.data.local.SlotEntity
import uk.georgehall.whenthefis.data.remote.ArchiveItemDto
import uk.georgehall.whenthefis.data.remote.ArchivePage
import uk.georgehall.whenthefis.data.remote.ConfigDto
import uk.georgehall.whenthefis.data.remote.CountsDto
import uk.georgehall.whenthefis.data.remote.HouseholdAssigneeDto
import uk.georgehall.whenthefis.data.remote.SyncDto
import uk.georgehall.whenthefis.data.remote.TaskDto
import uk.georgehall.whenthefis.data.remote.TodayDto
import uk.georgehall.whenthefis.data.repo.toEntity
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.PersonFilter
import uk.georgehall.whenthefis.domain.TaskDraft
import uk.georgehall.whenthefis.domain.assigneeChoices
import uk.georgehall.whenthefis.domain.toDomain
import uk.georgehall.whenthefis.push.DigestItem
import uk.georgehall.whenthefis.push.DigestState
import uk.georgehall.whenthefis.push.PushPayload
import uk.georgehall.whenthefis.sync.SyncHealth
import uk.georgehall.whenthefis.sync.stampChanged
import uk.georgehall.whenthefis.ui.archive.groupByUkDay
import uk.georgehall.whenthefis.ui.archive.mergePage
import uk.georgehall.whenthefis.ui.tasks.noReminderWillSend
import uk.georgehall.whenthefis.widget.summaryCounts

private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

class SyncStampTest {
    @Test fun refetchesOnlyWhenTheStampMoves() {
        assertFalse(stampChanged("s1", "s1"))
        assertTrue(stampChanged("s2", "s1"))
        assertTrue(stampChanged("s1", null))
        assertTrue(stampChanged("", "s1")) // no stamp from the server: always refetch
        assertTrue(stampChanged("s1", "s1", force = true))
    }

    @Test fun readsSyncResponse() {
        val s = json.decodeFromString(SyncDto.serializer(),
            """{"stamp":"abc","tasks_changed_at":"2026-12-25T10:00:00Z","completions_changed_at":null,"today":"2026-12-25","server_time":"2026-12-25T21:37:00Z","poll_seconds":60,"new":1}""")
        assertEquals("abc", s.stamp); assertEquals(60, s.pollSeconds); assertEquals("2026-12-25", s.today)
    }

    @Test fun staleAfterThreeFailuresOfflineOrThreeMinutes() {
        val now = 1_000_000_000L
        assertFalse(SyncHealth(lastSuccessAt = now - 60_000).isStale(now))
        assertTrue(SyncHealth(lastSuccessAt = now - 4 * 60_000).isStale(now))
        assertTrue(SyncHealth(lastSuccessAt = now, failures = 3).isStale(now))
        assertTrue(SyncHealth(lastSuccessAt = now, online = false).isStale(now))
    }
}

class DigestStateTest {
    private val p = PushPayload.from(mapOf(
        "type" to "digest", "title" to "✨ Rise and shine ✨", "body" to "🦋 Today, you need to: 🦋", "tag" to "digest:p1",
        "expires_in" to "7800", "total" to "3", "all_done" to "false",
        "items" to """[{"task_id":"t1","due_date":"2026-12-25","text":"Wash up · 16:00"},{"task_id":"t2","due_date":"2026-12-24","text":"Bins (missed yesterday)"}]""",
    ))

    @Test fun bodyIsTheFirstLineAndCapShowsMore() {
        val d = DigestState.from(p, now = 0)
        assertEquals(listOf("🦋 Today, you need to: 🦋", "Wash up · 16:00", "Bins (missed yesterday)"), d.lines)
        assertEquals(1, d.more)
        assertEquals("digest:p1", d.tag)
        assertEquals(7_800_000L, d.expiresAt)
    }

    @Test fun removesTickedLinesThenAllDone() {
        val single = DigestState.from(p.copy(total = 2), now = 0)
        val one = single.without(setOf("t1:2026-12-25"), now = 0)!!
        assertEquals(listOf("Bins (missed yesterday)"), one.items.map { it.text })
        assertNull(one.without(setOf("t9:2026-12-25"), now = 0)) // nothing changed: don't re-post
        // A missed job no longer on the board was ticked (or removed).
        val done = one.without(emptySet(), openKeys = setOf("t3:2026-12-25"), today = "2026-12-25", now = 0)!!
        assertTrue(done.allDone)
        assertEquals(DigestState.ALL_DONE_TITLE, done.title)
        assertEquals(DigestState.ALL_DONE_BODY, done.body)
        assertTrue(done.lines.isEmpty())
        assertEquals(DigestState.ALL_DONE_MS, done.expiresAt)
    }

    @Test fun linesWithoutATaskAreNeverRemoved() {
        val d = DigestState("digest:p1", "t", "b", listOf(DigestItem(null, null, "Note"), DigestItem("t1", "2026-12-25", "Job")), 0, 10)
        val after = d.without(setOf("t1:2026-12-25"), openKeys = emptySet(), today = "2026-12-25", now = 0)!!
        assertEquals(listOf("Note"), after.items.map { it.text })
        assertFalse(after.allDone)
    }

    @Test fun moreLeftMeansNotAllDone() {
        val d = DigestState.from(p, now = 0).without(setOf("t1:2026-12-25", "t2:2026-12-24"), now = 0)!!
        assertFalse(d.allDone); assertEquals(1, d.more)
    }

    @Test fun serverAllDone() {
        val d = DigestState.from(p.copy(allDone = true, items = emptyList(), lines = emptyList()), now = 0)
        assertTrue(d.allDone); assertEquals(DigestState.ALL_DONE_TITLE, d.title); assertTrue(d.lines.isEmpty())
        assertTrue(PushPayload.from(mapOf("type" to "digest", "all_done" to "true")).allDone)
    }
}

class ArchivePagingTest {
    private fun item(id: String, at: String) = ArchiveItemDto(id = id, taskId = "t$id", title = id, dueDate = "2026-12-24", completedAt = at)

    @Test fun firstPageReplacesLaterPagesAppend() {
        val p0 = ArchivePage(listOf(item("a", "2026-12-25T10:00:00Z"), item("b", "2026-12-25T09:00:00Z")), total = 3, limit = 2, offset = 0)
        val shown = mergePage(listOf(item("old", "2026-12-01T10:00:00Z")), p0)
        assertEquals(listOf("a", "b"), shown.map { it.id })
        val p1 = ArchivePage(listOf(item("b", "2026-12-25T09:00:00Z"), item("c", "2026-12-24T09:00:00Z")), total = 3, limit = 2, offset = 2)
        assertEquals(listOf("a", "b", "c"), mergePage(shown, p1).map { it.id })
    }

    @Test fun groupsByUkDayOfCompletion() {
        // 23:30 UTC in summer is 00:30 the next day in the UK.
        val g = groupByUkDay(listOf(item("a", "2026-07-01T23:30:00Z"), item("b", "2026-07-01T12:00:00Z")))
        assertEquals(listOf("2026-07-02", "2026-07-01"), g.map { it.first.toString() })
    }

    @Test fun readsArchiveResponse() {
        val page = json.decodeFromString(ArchivePage.serializer(),
            """{"items":[{"id":"c1","task_id":"t1","title":"Bins","due_date":"2026-12-24","profile_id":null,"completed_by":"p1","completed_at":"2026-12-24T19:00:00Z","kind":"task","assignee_type":"either","repeats":true,"recurrence_text":"Weekly","task_archived":false}],"total":1,"limit":50,"offset":0}""")
        assertEquals("t1", page.items.single().taskId); assertTrue(page.items.single().repeats)
    }
}

class SummaryMappingTest {
    private val today = json.decodeFromString(TodayDto.serializer(), """{"date":"2026-12-25","today":[],"overdue":[],"upcoming":[],
        "summary":{"all":{"outstanding":4,"overdue":2,"done":1},"shared":{"outstanding":1,"overdue":0,"done":0},
        "people":[{"id":"p1","name":"Joanne","outstanding":1,"overdue":1,"done":1},{"id":"p2","name":"George","outstanding":2,"overdue":1,"done":0}]}}""")

    @Test fun mapsEachFilter() {
        val s = today.summary
        assertEquals(CountsDto(4, 2, 1), summaryCounts(s, PersonFilter.Everyone, "p1"))
        assertEquals(CountsDto(1, 0, 0), summaryCounts(s, PersonFilter.Shared, "p1"))
        assertEquals(CountsDto(2, 1, 0), summaryCounts(s, PersonFilter.Of("p2"), "p1"))
        assertEquals(CountsDto(2, 1, 1), summaryCounts(s, PersonFilter.Me, "p1"))
        assertEquals(CountsDto(), summaryCounts(s, PersonFilter.Of("nobody"), "p1"))
        assertNull(summaryCounts(null, PersonFilter.Everyone, "p1")) // older server: count locally
    }
}

class AssigneeChoicesTest {
    private val people = listOf(Person("p1", "Joanne", "pink"), Person("p2", "George", "blue"))

    @Test fun peopleThenHousehold() {
        val config = json.decodeFromString(ConfigDto.serializer(),
            """{"api_version":"1.10.0","features":{"both_assignee":false},"assignees":{"household":{"label":"Household","assignee_type":"either","assignee_id":null,"column":"shared"},"allow_both":false}}""")
        val c = assigneeChoices(people, config.assignees?.household, allowBoth = config.assignees!!.allowBoth)
        assertEquals(listOf("Joanne", "George", "Household"), c.map { it.label })
        assertEquals("either", c.last().assigneeType); assertNull(c.last().assigneeId)
        assertFalse(c.any { it.label == "Either" || it.label == "Both" })
    }

    @Test fun householdDefaultsWithoutConfig() {
        assertEquals("Household", assigneeChoices(emptyList(), null, false).single().label)
        assertEquals(HouseholdAssigneeDto().assigneeType, "either")
    }
}

class FeatureGatingTest {
    private val allOff = """{"reminder_repeat":false,"todo_digest":false,"categories":false,"both_assignee":false,"sync_stamp":false,"archive":false,"similar_tasks":false,"today_summary":false,"self_assign_notice":false,"reminder_info":false}"""

    @After fun reset() { ServerFlags.categories = true; ServerFlags.both = true }

    @Test fun everyFlagOff() {
        listOf("reminder_repeat", "todo_digest", "categories", "both_assignee", "sync_stamp", "archive", "similar_tasks", "today_summary", "self_assign_notice", "reminder_info")
            .forEach { assertFalse(it, featureFlag(allOff, it, default = true)) }
    }

    @Test fun olderServerKeepsOldBehaviour() {
        assertTrue(featureFlag(null, "categories", true))
        assertFalse(featureFlag(null, "similar_tasks", false))
        assertTrue(featureFlag("not json", "categories", true))
        assertTrue(featureFlag("{}", "categories", true))
    }

    @Test fun categoriesOffHidesThemAndNeverSendsOne() {
        ServerFlags.categories = false
        val slot = SlotEntity("2026-12-25", "today", "k", 0, "t1", "Bins", "2026-12-25", null, "task", null, "p1", "p1", "Joanne", "pink",
            "person", "c1", "Kitchen", "green", null, emptyList(), null, "todo", null, false, null).toDomain()
        assertNull(slot.categoryId); assertNull(slot.categoryName); assertNull(slot.categoryColour)
        assertFalse(TaskDraft(title = "Bins", startDate = "2026-12-25").toJson().containsKey("category_id"))
    }

    @Test fun oldBothTasksShowUnderHousehold() {
        val slot = SlotEntity("2026-12-25", "today", "k", 0, "t1", "Bins", "2026-12-25", null, "task", null, "p1", "p1", "Joanne", "pink",
            "both", null, null, null, null, emptyList(), null, "todo", null, false, null).toDomain()
        assertEquals("shared", slot.column)
        assertEquals("p1", slot.ownerId) // still one tick per person
    }

    @Test fun completedOneOffsAndReminderInfo() {
        val t = json.decodeFromString(TaskDto.serializer(),
            """{"id":"t1","title":"Post parcel","assignee_type":"person","assignee_id":"p1","recurrence":{"type":"none"},"start_date":"2026-12-25","due_time":"09:00","kind":"task","archived":false,"is_complete":true,"effective_reminder_offsets":[],"will_remind":false,"reminder_text":"No reminder set: a due time alone does not send one"}""")
            .toEntity()
        assertTrue(t.isComplete); assertEquals(false, t.willRemind)
        assertTrue(noReminderWillSend(null, t.willRemind, unchanged = true))
        assertFalse(noReminderWillSend(listOf(-60), t.willRemind, unchanged = false))
        assertTrue(noReminderWillSend(emptyList(), null, unchanged = false))
        assertFalse(noReminderWillSend(null, null, unchanged = true)) // unknown: say nothing
    }
}
