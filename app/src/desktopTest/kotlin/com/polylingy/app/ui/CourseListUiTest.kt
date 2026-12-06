package com.polylingy.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import com.polylingy.app.APP_VERSION_LABEL
import com.polylingy.app.MovableClock
import com.polylingy.client.DesktopStorage
import kotlinx.datetime.LocalDateTime
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Course list scenarios; see docs/testing.md.
class CourseListUiTest {
    private fun flat(name: String) = """{ "name": "$name", "rules": { "picker": { "type": "conveyor" } },
        "topics": [ { "title": "Greetings", "exercises": [ { "type": "gaps", "items": [ { "text": "{{Hola}}!" } ] } ] } ] }"""

    @Test fun firstLaunchShowsTheSampleCourse() = appTest(seed = { it.seedSample() }) {
        text("English Grammar Sampler").assertIsDisplayed()
        text("A short sample course: one unit with a page of theory and one exercise of every kind.").assertIsDisplayed()
        text("6 new for today").assertIsDisplayed()
        text("0 of 6 learned").assertIsDisplayed()
        text("0%").assertIsDisplayed()
        screenshot("course-list")
    }

    @Test fun appVersionIsShownOnTheCourseList() = appTest {
        text(APP_VERSION_LABEL).assertIsDisplayed()
    }

    @Test fun coursesAreListedOldestFirst() = appTest(seed = {
        val clock = it.clock as MovableClock
        clock.now = LocalDateTime(2026, 1, 10, 12, 0)
        it.seedCourse(flat("Newer"))
        clock.now = LocalDateTime(2026, 1, 5, 12, 0)
        it.seedCourse(flat("Older"))
    }) {
        val older = text("Older").fetchSemanticsNode().boundsInRoot.top
        val newer = text("Newer").fetchSemanticsNode().boundsInRoot.top
        assertTrue(older < newer, "Older course should be above the newer one")
        assertEquals(2, test.onAllNodesWithText("0 of 1 learned").fetchSemanticsNodes().size)
    }

    @Test fun hoveringACourseOpensNoPopup() = appTest(seed = { it.seedSample() }) {
        text("English Grammar Sampler").performMouseInput { moveTo(center) }
        test.waitForIdle()
        assertEquals(1, test.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().size, "only the window, no popup")
        screenshot("course-list-hover")
    }

    @Test fun cardsShowWhatIsLeftForTodayUnderTheDailyLimit() = appTest(seed = {
        it.seedCourse(flat("No limit"))
        it.seedCourse("""{ "name": "German A1", "rules": { "picker": { "type": "conveyor", "newPerDay": 2 } },
            "topics": [ ${(1..5).joinToString(",") { n -> """{ "title": "T$n", "exercises": [ { "type": "gaps", "items": [ { "text": "{{a$n}}" } ] } ] }""" }} ] }""")
    }) {
        text("1 new").assertIsDisplayed()
        text("2 new for today").assertIsDisplayed()
        text("0 of 5 learned").assertIsDisplayed()
        screenshot("course-list-limit")
    }

    @Test fun removeCourseAsksFirst() = appTest(seed = { it.seedCourse(flat("Doomed")) }) {
        menu("Remove from my courses")
        text("Remove \"Doomed\" from your courses? It disappears on every device you are signed in on. Your progress stays; you can add the course again from the Library.").assertIsDisplayed()
        screenshot("course-remove-confirm")
        click("Cancel")
        text("Doomed").assertIsDisplayed()

        menu("Remove from my courses")
        click("OK")
        text("Doomed").assertDoesNotExist()
        text("Open the Library").assertIsDisplayed()
    }

    @Test fun aStoredCourseThatNoLongerReadsIsShownAndCanBeRemoved() {
        val dir = Files.createTempDirectory("polylingy-ui")
        DesktopStorage.open(dir).use { storage ->
            val course = com.polylingy.core.content.CourseJson.read(flat("Old format"), kotlin.time.Clock.System.now()).course
            storage.courses.save(course.copy(version = 1))
        }
        java.sql.DriverManager.getConnection("jdbc:sqlite:${dir.resolve("polylingy.db")}").use {
            it.createStatement().executeUpdate("UPDATE course_document SET body = replace(body, '\"topics\"', '\"topix\"')")
        }
        appTest(storage = { DesktopStorage.open(dir) }) {
            text("Old format").assertIsDisplayed()
            text("Can't open this course").assertIsDisplayed()
            screenshot("course-list-broken")
            menu("Remove")
            click("OK")
            text("Old format").assertDoesNotExist()
        }
        dir.toFile().deleteRecursively()
    }

    // A run from the sources says so in brackets after the version; the installed app shows the version alone.
    @Test fun aRunFromTheSourcesIsToldApartFromTheInstalledApp() {
        appTest(seed = { it.seedSample() }, buildNote = "from sources") {
            text("$APP_VERSION_LABEL (from sources)").assertIsDisplayed()
            screenshot("course-list-from-sources")
        }
        appTest(seed = { it.seedSample() }) {
            text(APP_VERSION_LABEL).assertIsDisplayed()
        }
    }
}
