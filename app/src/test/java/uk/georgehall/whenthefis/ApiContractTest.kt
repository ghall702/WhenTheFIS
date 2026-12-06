package uk.georgehall.whenthefis

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import uk.georgehall.whenthefis.data.remote.HubApi
import uk.georgehall.whenthefis.data.remote.toApiException
import uk.georgehall.whenthefis.domain.Recurrence
import uk.georgehall.whenthefis.domain.TaskDraft

/** Decodes responses shaped exactly like the live server's ({ data } envelopes, snake_case fields). */
class ApiContractTest {
    private lateinit var server: MockWebServer
    private lateinit var api: HubApi
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; encodeDefaults = true; isLenient = true }

    @Before fun setUp() {
        server = MockWebServer(); server.start()
        api = Retrofit.Builder().baseUrl(server.url("/api/public/v1/")).client(OkHttpClient())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build().create(HubApi::class.java)
    }

    @After fun tearDown() = server.shutdown()

    private fun respond(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setHeader("content-type", "application/json").setBody(body))

    @Test fun decodesToday() = runTest {
        respond("""{"data":{"date":"2026-12-06","done":1,"total":2,"today":[
          {"key":"t1:2026-12-06:p1","column":"p1","kind":"task","notes":null,"category_id":null,"category_name":null,"category_colour":null,
           "owner_colour":"teal","waiting_on_id":null,"waiting_on":null,"reminder_minutes":15,"steps":["a","b"],"recurrence_text":"Every day",
           "status_label":"To do","task_id":"t1","title":"Bins","due_date":"2026-12-06","due_time":"18:30:00","owner_id":"p1","owner":"Jo",
           "assignee_type":"person","status":"due_soon","completed":false,"completed_by":null,"completed_at":null}],
          "overdue":[],"upcoming":[]}}""")
        val t = api.today("2026-12-06").data
        assertEquals(2, t.total)
        assertEquals("Bins", t.today[0].title)
        assertEquals(listOf("a", "b"), t.today[0].steps)
        assertEquals("due_soon", t.today[0].status)
        val req = server.takeRequest()
        assertEquals("/api/public/v1/today?date=2026-12-06", req.path)
    }

    @Test fun decodesBootstrapWithExtraFields() = runTest {
        respond("""{"data":{"me":{"profile":{"id":"p1","email":"a@b.c","display_name":"Jo","colour":"teal","approved":true,"disabled":false,
          "notify_enabled":true,"quiet_start":"22:00:00","quiet_end":null,"summary_time":null,"created_at":"x","unknown_new_field":1},"isAdmin":true},
          "people":[{"id":"p1","display_name":"Jo","colour":"teal","email":"a@b.c","in_household":true,"approved":true,"disabled":false}],
          "categories":[{"id":"c1","name":"Home","colour":"rose","is_private":false,"sort":0,"created_at":"x"}],
          "tasks":[{"id":"t1","title":"Bins","notes":null,"category_id":"c1","assignee_type":"either","assignee_id":null,"waiting_on_id":null,
            "recurrence":{"type":"weekdays","days":[1,4]},"start_date":"2026-01-01","due_time":null,"end_date":null,"reminder_minutes":null,
            "kind":"task","archived":false,"created_by":"p1","created_at":"x","updated_at":"x",
            "steps":[{"id":"s1","task_id":"t1","title":"Wheel out","sort":0}],"recurrence_text":"Mon, Thu","next_due":"2026-12-07"}],
          "transfers":[],"today":{"date":"2026-12-06","done":0,"total":0,"today":[],"overdue":[],"upcoming":[]},
          "unread_notifications":3,"server":{"today":"2026-12-06","now_minutes":600,"timezone":"Europe/London","api_version":"1.1.0"}}}""")
        val b = api.bootstrap("2026-12-06").data
        assertTrue(b.me.isAdmin)
        assertEquals("22:00:00", b.me.profile?.quietStart)
        assertEquals(listOf(1, 4), b.tasks[0].recurrence.days)
        assertEquals("Wheel out", b.tasks[0].steps[0].title)
        assertEquals(3, b.unreadNotifications)
    }

    @Test fun errorEnvelopeMapsToCode() = runTest {
        respond("""{"error":"Waiting for approval","code":"pending_approval"}""", 403)
        val e = runCatching { api.me() }.exceptionOrNull()!!.toApiException()
        assertEquals("pending_approval", e.code)
        assertEquals("Waiting for approval", e.message)
        assertEquals(403, e.status)
    }

    @Test fun taskDraftSendsExplicitNullsAndWeekdays() {
        val d = TaskDraft(title = " Bins ", startDate = "2026-12-06", assigneeType = "either", assigneeId = "p1",
            recurrence = Recurrence("weekdays", listOf(4, 1)), steps = listOf("x", " "))
        val o = d.toJson()
        assertEquals("Bins", o["title"]!!.jsonPrimitive.content)
        assertEquals(kotlinx.serialization.json.JsonNull, o["assignee_id"]) // only for "person"
        assertEquals(kotlinx.serialization.json.JsonNull, o["due_time"])
        assertEquals("[1,4]", o["recurrence"]!!.jsonObject["days"].toString())
        assertEquals("[\"x\"]", o["steps"].toString())
    }

    @Test fun offlineIsTransient() {
        val e = java.io.IOException("boom").toApiException()
        assertTrue(e.isOffline && e.isTransient)
        assertNull(null)
    }
}
