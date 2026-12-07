package uk.georgehall.whenthefis

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.georgehall.whenthefis.update.UpdateManifest
import java.io.File

class UpdateManifestTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun parsesReleaseScriptOutput() {
        val m = json.decodeFromString(UpdateManifest.serializer(), """
            {"version_code": 3, "version_name": "1.2.0", "apk_url": "https://example.com/a.apk?v=3",
             "sha256": "abc", "size_bytes": 4200000, "min_version_code": 0, "notes": "Hi", "released_at": "2026-12-07T00:00:00Z", "extra": 1}
        """.trimIndent())
        assertEquals(3, m.versionCode)
        assertEquals("1.2.0", m.versionName)
        assertTrue(m.isNewerThan(2))
        assertFalse(m.isNewerThan(3))
        assertFalse(m.isRequiredFor(2))
    }

    @Test fun requiredWhenBelowMinimum() {
        val m = UpdateManifest(5, "2.0.0", "https://example.com/a.apk", minVersionCode = 5)
        assertTrue(m.isRequiredFor(4))
        assertFalse(m.isRequiredFor(5))
    }

    @Test fun committedManifestParses() {
        val f = listOf(File("../dist/latest.json"), File("dist/latest.json")).first { it.exists() }
        val m = json.decodeFromString(UpdateManifest.serializer(), f.readText())
        assertTrue(m.apkUrl.startsWith("https://"))
        assertEquals(64, m.sha256?.length)
    }
}
