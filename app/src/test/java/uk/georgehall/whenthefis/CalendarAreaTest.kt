package uk.georgehall.whenthefis

import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.georgehall.whenthefis.data.remote.SlideshowPhotoDto
import uk.georgehall.whenthefis.ui.kitchen.DefaultCalendarArea
import uk.georgehall.whenthefis.ui.kitchen.areaOnScreen

class CalendarAreaTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun parsesTheGuideExample() {
        val p = json.decodeFromString<SlideshowPhotoDto>("""{"id":"p1","slide_url":"s","thumb_url":"t",
            "calendar_area":{"source":"ai","pending":false,"at_3840x2160":{"x":2728,"y":1352,"width":1016,"height":712},
            "fraction":{"x":0.710417,"y":0.625926,"width":0.264583,"height":0.32963}}}""")
        val f = p.calendarArea!!.fraction!!
        assertEquals(0.710417f, f.x, 1e-6f); assertEquals(0.32963f, f.height, 1e-6f)
        assertEquals("ai", p.calendarArea!!.source)
        // Older photos / servers without the field still parse.
        assertEquals(null, json.decodeFromString<SlideshowPhotoDto>("""{"id":"p","slide_url":"s","thumb_url":"t"}""").calendarArea)
    }

    @Test fun mapsOnto16by9WithAMargin() {
        // 1920 × 1080 dp screen: the 1920×1080 guide values (1364, 676, 508 × 356), shrunk 6% each side.
        val f = uk.georgehall.whenthefis.data.remote.AreaFraction(0.710417f, 0.625926f, 0.264583f, 0.32963f)
        val r = areaOnScreen(f, 1920.dp, 1080.dp)
        assertEquals(1364f + 508f * .06f, r.x.value, 1f)
        assertEquals(676f + 356f * .06f, r.y.value, 1f)
        assertEquals(508f * .88f, r.w.value, 1f)
        assertEquals(356f * .88f, r.h.value, 1f)
    }

    @Test fun staysOnA16by10Tablet() {
        // 1280 × 800: the slide is drawn 1422 wide and trimmed at the sides; the default corner must stay on screen.
        val r = areaOnScreen(DefaultCalendarArea, 1280.dp, 800.dp)
        assertTrue(r.x.value >= 16f && r.x.value + r.w.value <= 1280f - 16f + 0.01f)
        assertTrue(r.y.value >= 16f && r.y.value + r.h.value <= 800f - 16f)
        assertTrue(r.w.value > 300f && r.h.value > 250f)
    }
}
