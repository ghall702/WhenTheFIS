package uk.georgehall.whenthefis

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.georgehall.whenthefis.core.Chime
import uk.georgehall.whenthefis.core.Crop
import uk.georgehall.whenthefis.data.local.SlotEntity
import uk.georgehall.whenthefis.data.remote.Envelope
import uk.georgehall.whenthefis.data.remote.GoodStuffCapabilities
import uk.georgehall.whenthefis.data.remote.GoodStuffHomeDto
import uk.georgehall.whenthefis.data.remote.IdeaDto
import uk.georgehall.whenthefis.data.remote.IdleDto
import uk.georgehall.whenthefis.data.remote.MemoryDto
import uk.georgehall.whenthefis.data.remote.OccurrencePage
import uk.georgehall.whenthefis.data.remote.ScheduleIdeaResponse
import uk.georgehall.whenthefis.data.remote.SlideshowPhotoDto
import uk.georgehall.whenthefis.data.remote.TaskDto
import uk.georgehall.whenthefis.data.repo.countdown
import uk.georgehall.whenthefis.data.repo.toEntity
import uk.georgehall.whenthefis.domain.TaskDraft
import uk.georgehall.whenthefis.domain.toBoard
import uk.georgehall.whenthefis.ui.theme.Themes
import kotlin.math.abs

/** The Good Stuff contract (1.5.0) fixtures, the 16:9 crop maths, themes and the chime. */
class GoodStuffTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    private val fixtures: JsonObject by lazy {
        json.parseToJsonElement(javaClass.getResource("/goodstuff/fixtures.json")!!.readText()).jsonObject
    }
    private inline fun <reified T> fx(name: String): T = json.decodeFromJsonElement(Envelope.serializer(kotlinx.serialization.serializer<T>()), fixtures[name] as JsonElement).data

    @Test fun capabilitiesGateFeatures() {
        val on = fx<GoodStuffCapabilities>("capabilities")
        assertTrue(on.features.goodStuff && on.features.memoryPhotos && on.features.idleDisplay)
        assertEquals(2000, on.limits.memoryNoteMax)
        val off = fx<GoodStuffCapabilities>("capabilities_feature_unavailable")
        assertFalse(off.features.memoryPhotos)
        assertFalse(off.features.sharedSummary)
        // A server without the feature at all counts as everything off.
        assertFalse(GoodStuffCapabilities().features.goodStuff)
    }

    @Test fun homeAndFeeds() {
        val home = fx<GoodStuffHomeDto>("home_populated")
        assertEquals(3, home.items.size)
        assertEquals(0, home.items[0].daysUntil)
        assertEquals("19:30", home.items[1].time)
        assertEquals(9, home.summary!!.thisWeek)
        val up = fx<OccurrencePage>("upcoming_page")
        assertFalse(up.end); assertTrue(up.nextCursor != null)
        val past = fx<OccurrencePage>("past_page")
        assertTrue(past.end); assertNull(past.nextCursor)
        assertEquals("Laughed all evening", past.items[0].memory!!.note)
        // A past date with nothing saved is an invitation, never a record of going.
        assertFalse(past.items[1].memory!!.exists)
    }

    @Test fun ideasScheduleMemoryIdleSlides() {
        assertEquals("active", fx<List<IdeaDto>>("ideas_list").single().state)
        val s = fx<ScheduleIdeaResponse>("schedule_idea_response")
        assertEquals("scheduled", s.idea.state)
        assertTrue(s.appointment!!.isGoodStuff)
        assertTrue(fx<ScheduleIdeaResponse>("schedule_idea_second_device").alreadyScheduled)
        val m = fx<MemoryDto>("memory_with_photo")
        assertTrue(m.hasPhoto); assertEquals(3600, m.photoUrlExpiresInSeconds)
        val idle = fx<IdleDto>("idle_opted_in")
        assertTrue(idle.enabled); assertEquals("Day at the coast", idle.items.single().title)
        assertFalse(fx<IdleDto>("idle_disabled").enabled)
        val p = fx<SlideshowPhotoDto>("slideshow_photo")
        assertEquals(2268, p.crop!!.height)
    }

    @Test fun featuredAppointmentFlagsAreCached() {
        val e = fx<TaskDto>("appointment_featured").toEntity()
        assertTrue(e.isGoodStuff && e.displayOnIdle)
        val n = fx<TaskDto>("appointment_normal").toEntity()
        assertFalse(n.isGoodStuff || n.displayOnIdle)
    }

    @Test fun draftSendsGoodStuffOnlyForAppointments() {
        val appt = TaskDraft(title = "Day at the coast", kind = "appointment", assigneeType = "either", startDate = "2026-06-20", dueTime = "10:30", isGoodStuff = true, displayOnIdle = true)
        val body = appt.toJson()
        assertEquals(JsonPrimitive(true), body["is_good_stuff"])
        assertEquals(JsonPrimitive(true), body["display_on_idle"])
        assertNull(appt.copy(kind = "task").toJson()["is_good_stuff"])
        val saved = appt.copy(id = "a1")
        assertEquals(JsonObject(mapOf("is_good_stuff" to JsonPrimitive(false), "display_on_idle" to JsonPrimitive(false))), saved.copy(isGoodStuff = false).toPatch(saved))
        assertEquals(JsonObject(mapOf("display_on_idle" to JsonPrimitive(false))), saved.copy(displayOnIdle = false).toPatch(saved))
        assertTrue(saved.toPatch(saved).isEmpty())
    }

    @Test fun plansNeverCountAsChores() {
        fun slot(key: String, good: Boolean, done: Boolean) = SlotEntity(
            boardDate = "2026-06-10", section = "today", key = key, position = 0, taskId = key, title = key, dueDate = "2026-06-10", dueTime = null,
            kind = if (good) "appointment" else "task", notes = null, column = "shared", ownerId = null, owner = null, ownerColour = null,
            assigneeType = "either", categoryId = null, categoryName = null, categoryColour = null, waitingOn = null, steps = emptyList(),
            recurrenceText = null, status = if (done) "done" else "todo", statusLabel = null, completed = done, completedBy = null, isGoodStuff = good,
        )
        val b = listOf(slot("bins", false, true), slot("hoover", false, false), slot("coast", true, false)).toBoard("2026-06-10")
        assertEquals(3, b.today.size)
        assertEquals(1, b.done); assertEquals(2, b.total)
    }

    @Test fun cropIsSixteenByNine() {
        // The server's default for a 4032×3024 phone photo, as in the fixture.
        assertEquals(Crop(0, 378, 4032), Crop.of(4032, 3024))
        assertEquals(2268, Crop.of(4032, 3024).height)
        // Already wide: full height, centred.
        val wide = Crop.of(6000, 2000)
        assertEquals(3555, wide.width); assertEquals(0, wide.y)
        // Zoomed into a corner stays inside the picture.
        val z = Crop.of(4032, 3024, zoom = 4f, cx = 0f, cy = 1f)
        assertEquals(1008, z.width); assertEquals(0, z.x); assertEquals(3024 - z.height, z.y)
        // Never narrower than the server minimum.
        assertEquals(Crop.MIN_WIDTH, Crop.of(4032, 3024, zoom = 1000f).width)
        assertTrue(abs(z.height * 16.0 / 9 - z.width) <= 2)
    }

    @Test fun themes() {
        assertEquals(18, Themes.all.size)
        assertEquals(18, Themes.all.map { it.id }.toSet().size)
        assertEquals("Android 14", Themes.all.first().name)
        assertEquals(Themes.Android14, Themes.byId("no-such-theme"))
        assertEquals(Themes.Android14, Themes.byId(null))
        Themes.all.forEach { assertEquals(6, it.people.size) }
    }

    @Test fun countdownWords() {
        assertEquals("Today", countdown(0)); assertEquals("Tomorrow", countdown(1)); assertEquals("In 5 days", countdown(5))
        assertEquals("In 3 weeks", countdown(21)); assertEquals("In 4 months", countdown(120))
    }

    @Test fun chimeIsGentle() {
        val pcm = Chime.render()
        assertEquals((Chime.RATE * 1.9).toInt(), pcm.size)
        // Writes a preview to listen to: app/build/chime-preview.wav
        java.io.File("build/chime-preview.wav").apply { parentFile?.mkdirs() }.writeBytes(wav(pcm))
        val peak = pcm.maxOf { abs(it.toInt()) }
        assertTrue(peak in 8000..(Short.MAX_VALUE * 0.33).toInt())
        // Fades out: the last 50 ms are near silent.
        assertTrue(pcm.takeLast(Chime.RATE / 20).maxOf { abs(it.toInt()) } < 600)
    }

    private fun wav(pcm: ShortArray): ByteArray {
        val data = java.nio.ByteBuffer.allocate(44 + pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVE".toByteArray())
        data.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(Chime.RATE).putInt(Chime.RATE * 2).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(pcm.size * 2)
        pcm.forEach { data.putShort(it) }
        return data.array()
    }
}
