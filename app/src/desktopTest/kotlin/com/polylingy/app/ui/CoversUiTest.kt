package com.polylingy.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import com.polylingy.client.CatalogApi
import com.polylingy.client.CatalogEntry
import com.polylingy.client.CourseSource
import com.polylingy.client.CoverImage
import com.polylingy.core.content.AppVersion
import com.polylingy.core.sync.PublishedCourse
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

// Covers on the tiles (docs/content-format.md, "cover"): the library's, a course's own and a unit's.
@OptIn(ExperimentalTestApi::class)
class CoversUiTest {
    /** A picture that is easy to tell on a screenshot: a coloured square with a lighter disc. */
    private fun png(background: Color, disc: Color = Color.WHITE): ByteArray {
        val image = BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = background; g.fillRect(0, 0, 256, 256)
        g.color = disc; g.fillOval(64, 64, 128, 128)
        g.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private val coverName = "a".repeat(64) + ".png"

    private class FakeCatalog(private val coverName: String, private val bytes: ByteArray) : CatalogApi {
        val withCover = Uuid.random(); val without = Uuid.random()
        val asked = mutableListOf<List<Uuid>>()
        override fun list() = listOf(
            CatalogEntry(withCover, "Movies English", 3, AppVersion(0, 9, 3), coverName),
            CatalogEntry(without, "Spanish Basics", 1, AppVersion(0, 9, 3)),
        )
        override fun covers(ids: List<Uuid>): Map<Uuid, CoverImage> {
            asked += ids
            return ids.filter { it == withCover }.associateWith { CoverImage(coverName, bytes) }
        }
        override fun course(id: Uuid) = PublishedCourse(id, 1, "h", AppVersion(0, 9, 3), """{ "id": "$id", "name": "X", "topics": [ { "title": "T", "exercises": [ { "type": "gaps", "items": [ { "text": "{{a}}" } ] } ] } ] }""")
        override fun files(id: Uuid, progress: (Float) -> Unit) = emptyMap<String, ByteArray>()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.has(t: String) = onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()

    @Test fun theLibraryFetchesTheCoversThatAreMissingAndShowsThem() {
        val catalog = FakeCatalog(coverName, png(Color(0x2D6A8A)))
        appTest(catalogApi = catalog) {
            click("Library")
            test.waitUntil(timeoutMillis = 5_000) { test.has("Movies English") }
            // The cover is drawn with its course's name as its description; the course without one keeps its initials.
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithContentDescription("Movies English").fetchSemanticsNodes().isNotEmpty() }
            text("SB").assertIsDisplayed()
            screenshot("library-covers")
            assertEquals(listOf(listOf(catalog.withCover)), catalog.asked, "only the course that has a cover is asked for, in one request")
        }
    }

    @Test fun aCourseAndItsUnitsShowTheirOwnCoversInsteadOfInitialsAndNumbers() {
        val course = """{ "id": "${Uuid.random()}", "name": "Movies English", "cover": "images/logo.png",
            "units": [ { "title": "Dune", "cover": "images/dune.png", "topics": [ { "title": "T", "exercises": [ { "type": "gaps", "items": [ { "text": "{{a}}" } ] } ] } ] },
                       { "title": "Lambs", "topics": [ { "title": "U", "exercises": [ { "type": "gaps", "items": [ { "text": "{{b}}" } ] } ] } ] } ] }"""
        appTest(seed = {
            it.library.import(CourseSource("c.zip", course, mapOf("images/logo.png" to png(Color(0x9A4B12)), "images/dune.png" to png(Color(0x5B3F7A)))))
        }) {
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithContentDescription("Movies English").fetchSemanticsNodes().isNotEmpty() }
            screenshot("course-cover")
            click("Movies English")
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithContentDescription("Dune").fetchSemanticsNodes().isNotEmpty() }
            text("2").assertIsDisplayed() // the unit without a cover keeps its number
            screenshot("unit-covers")
        }
    }
}
