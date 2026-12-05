package com.polylingy.client

import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.CourseService
import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.ports.Clock
import com.polylingy.core.sync.PublishedCourse
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The library of the learner: the catalog set against this device, adding and updating. */
class LibraryTest {
    private val storage = DesktopStorage.inMemory()
    private val dir = Files.createTempDirectory("polylingy-library")
    private val now = Instant.parse("2026-12-05T10:00:00Z")
    private val clock = Clock { ZonedInstant(now, TimeZone.UTC) }
    private val app = AppVersion(0, 9, 0)
    private val topics = mutableMapOf<Uuid, Pair<Uuid, Uuid>>()

    private class Fake : CatalogApi {
        val entries = mutableListOf<CatalogEntry>()
        val courses = mutableMapOf<Uuid, PublishedCourse>()
        val files = mutableMapOf<Uuid, Map<String, ByteArray>>()
        var down = false
        override fun list(): List<CatalogEntry> = if (down) throw AccountException(true, "Can't reach the server") else entries.toList()
        override fun course(id: Uuid) = courses[id]
        override fun files(id: Uuid, progress: (Float) -> Unit): Map<String, ByteArray> { progress(0.5f); return files[id].orEmpty() }
    }

    private val catalog = Fake()

    private val courseService = CourseService(storage.courses, storage.courseSettings, clock, app)
    private val courseLibrary = CourseLibrary(storage.courses, courseService, FileImageStore(dir.resolve("images")), { error("no network") }, CourseArchive, clock)
    private val library = Library(catalog, storage.courses, LibraryCourseInstaller(storage.courses, courseLibrary), storage.myCourses, app, { now })

    @AfterTest fun cleanUp() { storage.close(); dir.toFile().deleteRecursively() }

    private fun publish(id: Uuid, name: String, version: Int, minApp: AppVersion = AppVersion(0, 8, 11), picture: Boolean = false): CatalogEntry {
        val (topic, exercise) = topics.getOrPut(id) { Uuid.random() to Uuid.random() }
        val aside = if (picture) """"aside": { "image": { "src": "images/a.png", "alt": "A" } },""" else ""
        val json = """{ "id": "$id", "name": "$name", "version": $version, "topics": [ { "id": "$topic", "title": "T", "exercises": [ { "id": "$exercise", "type": "gaps", $aside "items": [ { "text": "{{x}}" } ] } ] } ] }"""
        val entry = CatalogEntry(id, name, version, minApp)
        catalog.entries.removeAll { it.id == id }
        catalog.entries += entry
        catalog.courses[id] = PublishedCourse(id, version, "h$version", minApp, json)
        if (picture) catalog.files[id] = mapOf("images/a.png" to byteArrayOf(7, 8))
        return entry
    }

    @Test fun everyCourseOfTheCatalogGetsTheActionItsStateCallsFor() {
        val fresh = Uuid.random(); val have = Uuid.random(); val old = Uuid.random(); val future = Uuid.random()
        publish(have, "B have", 1); publish(old, "C old", 1)
        library.install(have); library.install(old)
        publish(fresh, "A fresh", 1); publish(old, "C old", 2); publish(future, "D future", 1, minApp = AppVersion(0, 9, 1))
        val rows = library.rows().associate { it.entry.name to it.action }
        assertEquals(listOf("A fresh", "B have", "C old", "D future"), library.rows().map { it.entry.name }, "by name")
        assertEquals(LibraryAction.Add, rows["A fresh"])
        assertEquals(LibraryAction.Added, rows["B have"])
        assertEquals(LibraryAction.Update(have = 1), rows["C old"])
        assertEquals(LibraryAction.NeedsNewerApp, rows["D future"])
    }

    @Test fun addingPutsTheCourseWithItsPictureOnTheDeviceAndInTheList() {
        val id = Uuid.random()
        publish(id, "Spanish", 1, picture = true)
        val seen = mutableListOf<Float>()
        library.install(id) { seen += it }
        assertEquals("Spanish", storage.courses.get(id)!!.name)
        assertContentEquals(byteArrayOf(7, 8), courseLibrary.image(id, "images/a.png"))
        assertEquals(listOf(0.5f, 1f), seen)
        assertEquals(listOf(com.polylingy.core.sync.MyCourseEntry(id, true, now)), storage.myCourses.all(), "a guest has the list too: it is what tells a course came from the library")
        assertEquals(LibraryAction.Added, library.rows().single().action)
    }

    @Test fun updatingKeepsWhatTheLearnerDidAndTakesTheNewVersion() {
        val id = Uuid.random()
        publish(id, "Spanish", 1)
        library.install(id)
        publish(id, "Spanish", 2)
        library.install(id)
        assertEquals(2, storage.courses.get(id)!!.version)
    }

    @Test fun removingTakesTheCourseOffAndRecordsIt() {
        val id = Uuid.random()
        publish(id, "Spanish", 1)
        library.install(id)
        library.remove(id)
        assertEquals(null, storage.courses.get(id))
        assertEquals(listOf(com.polylingy.core.sync.MyCourseEntry(id, false, now)), storage.myCourses.all())
        assertEquals(LibraryAction.Add, library.rows().single().action)
    }

    @Test fun updatesNameTheCoursesOnThisDeviceThatTheLibraryHasANewerVersionOf() {
        val old = Uuid.random(); val same = Uuid.random(); val future = Uuid.random(); val notHere = Uuid.random()
        publish(old, "Old", 1); publish(same, "Same", 1); publish(future, "Future", 1)
        library.install(old); library.install(same); library.install(future)
        publish(old, "Old", 2); publish(future, "Future", 2, minApp = AppVersion(0, 9, 1)); publish(notHere, "Not here", 5)
        assertEquals(mapOf(old to 2), library.status().updates, "only a course that is here, is older and can be read by this app")
    }

    @Test fun anUnreachableCatalogMeansNoUpdatesRatherThanAnError() {
        catalog.down = true
        assertEquals(LibraryStatus(), library.status())
    }

    @Test fun aCourseThatLeftTheLibraryIsGoneButOneNeverFromItIsNot() {
        val left = Uuid.random(); val stays = Uuid.random(); val mine = Uuid.random()
        publish(left, "Left", 1); publish(stays, "Stays", 1)
        library.install(left); library.install(stays)
        courseLibrary.import("mine.json", """{ "id": "$mine", "name": "Mine", "topics": [ { "title": "T", "exercises": [ { "type": "gaps", "items": [ { "text": "{{x}}" } ] } ] } ] }""".toByteArray())
        catalog.entries.removeAll { it.id == left }
        assertEquals(setOf(left), library.status().gone)
        library.remove(left)
        assertEquals(emptySet(), library.status().gone, "once taken off the device it is not on it")
    }

    @Test fun aCourseThatIsGoneOrTooNewIsRefused() {
        val gone = Uuid.random()
        assertEquals("The course is no longer in the library", assertFailsWith<IllegalStateException> { library.install(gone) }.message)
        val future = Uuid.random()
        publish(future, "Future", 1, minApp = AppVersion(0, 9, 1))
        assertFailsWith<IllegalStateException> { library.install(future) }
        assertEquals(null, storage.courses.get(future))
    }

    @Test fun anUnreachableCatalogThrowsForTheScreenToShow() {
        catalog.down = true
        assertTrue(assertFailsWith<AccountException> { library.rows() }.unreachable)
    }
}
