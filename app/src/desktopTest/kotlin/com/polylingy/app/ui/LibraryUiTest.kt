package com.polylingy.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.polylingy.client.AccountException
import com.polylingy.client.CatalogApi
import com.polylingy.client.CatalogEntry
import com.polylingy.core.content.AppVersion
import com.polylingy.core.sync.PublishedCourse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

// The Library tab and the empty "My Courses" (docs/i4-design-decisions.md, round 3 to 5).
@OptIn(ExperimentalTestApi::class)
class LibraryUiTest {
    private class FakeCatalog : CatalogApi {
        val spanish = Uuid.random(); val future = Uuid.random()
        var down = false
        val entries = listOf(CatalogEntry(spanish, "Spanish Basics", 3, AppVersion(0, 8, 11)), CatalogEntry(future, "Newsroom English", 8, AppVersion(99, 0, 0)))
        override fun list() = if (down) throw AccountException(true, "Can't reach the server") else entries
        override fun course(id: Uuid) = PublishedCourse(
            id, 3, "h", AppVersion(0, 8, 11),
            """{ "id": "$id", "name": "Spanish Basics", "version": 3, "topics": [ { "title": "Greetings", "exercises": [ { "type": "gaps", "items": [ { "text": "{{Hola}}" } ] } ] } ] }""",
        )
        override fun files(id: Uuid, progress: (Float) -> Unit) = emptyMap<String, ByteArray>()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.hasText(t: String) = onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()

    @Test fun anEmptyMyCoursesPointsToTheLibrary() = appTest {
        test.onAllNodesWithText("My Courses")[0].assertIsDisplayed()
        text("No courses yet").assertIsDisplayed()
        screenshot("my-courses-empty")
        click("Open the Library")
        test.onAllNodesWithText("Library")[0].assertIsDisplayed()
    }

    @Test fun theLibraryListsTheCatalogAddsACourseAndMyCoursesHasIt() {
        val catalog = FakeCatalog()
        appTest(catalogApi = catalog) {
            click("Library")
            test.waitUntil(timeoutMillis = 5_000) { test.hasText("Spanish Basics") }
            text("Version 3").assertIsDisplayed()
            text("Update the app").assertIsDisplayed()
            screenshot("library")
            click("Add")
            test.waitUntil(timeoutMillis = 5_000) { test.hasText("Added") }
            screenshot("library-added")
            assertEquals("Spanish Basics", container.storage.courses.get(catalog.spanish)!!.name)
            click("My Courses")
            text("Spanish Basics").assertIsDisplayed()
        }
    }

    @Test fun aCourseThatHasANewerVersionInTheLibraryShowsArrowsAndUpdatesOnClick() {
        val catalog = FakeCatalog()
        val id = catalog.spanish
        appTest(
            seed = { it.seedCourse("""{ "id": "$id", "name": "Spanish Basics", "version": 1, "topics": [ { "title": "Greetings", "exercises": [ { "type": "gaps", "items": [ { "text": "{{Hola}}" } ] } ] } ] }""") },
            catalogApi = catalog,
        ) {
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodes(hasContentDescription("Update to version 3")).fetchSemanticsNodes().isNotEmpty() }
            test.onNodeWithContentDescription("Update to version 3").performMouseInput { moveTo(center) }
            test.waitUntil(timeoutMillis = 5_000) { test.hasText("Version 3 is in the library. Click to update; your progress stays.") }
            screenshot("course-update-arrows")
            test.onNodeWithContentDescription("Update to version 3").performClick()
            test.waitUntil(timeoutMillis = 5_000) { container.storage.courses.get(id)!!.version == 3 }
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodes(hasContentDescription("Update to version 3")).fetchSemanticsNodes().isEmpty() }
            text("Spanish Basics").assertIsDisplayed()
        }
    }

    @Test fun aCourseThatLeftTheLibraryShowsAnExclamationMarkAndStaysWithItsProgress() {
        val catalog = FakeCatalog()
        val gone = Uuid.random()
        appTest(
            seed = {
                it.seedCourse("""{ "id": "$gone", "name": "Old Course", "topics": [ { "title": "T", "exercises": [ { "type": "gaps", "items": [ { "text": "{{x}}" } ] } ] } ] }""")
                it.storage.myCourses.put(com.polylingy.core.sync.MyCourseEntry(gone, true, it.clock.now().instant))
            },
            catalogApi = catalog,
        ) {
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodes(hasContentDescription("No longer in the library")).fetchSemanticsNodes().isNotEmpty() }
            test.onNodeWithContentDescription("No longer in the library").performMouseInput { moveTo(center) }
            test.waitUntil(timeoutMillis = 5_000) { test.hasText("No longer in the library. It stays on this device, your progress is kept.") }
            screenshot("course-gone-from-library")
            text("Old Course").assertIsDisplayed()
        }
    }

    @Test fun aCourseNeedingANewerAppSaysSo() {
        appTest(catalogApi = FakeCatalog()) {
            click("Library")
            test.waitUntil(timeoutMillis = 5_000) { test.hasText("Newsroom English") }
            click("Update the app")
            text("\"Newsroom English\" was made with Polylingy 99.0.0 or newer. Install the latest version of the app to add it.").assertIsDisplayed()
        }
    }

    @Test fun anUnreachableLibraryOffersToTryAgain() {
        val catalog = FakeCatalog().apply { down = true }
        appTest(catalogApi = catalog) {
            click("Library")
            test.waitUntil(timeoutMillis = 5_000) { test.hasText("Can't load the library") }
            text("Can't reach the server").assertIsDisplayed()
            catalog.down = false
            click("Try again")
            test.waitUntil(timeoutMillis = 5_000) { test.hasText("Spanish Basics") }
        }
    }
}
