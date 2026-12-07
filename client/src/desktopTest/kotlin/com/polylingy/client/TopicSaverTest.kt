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
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A draft goes to the server first and comes back as an update of the course; a course that is not the one the server has is never added to. */
class TopicSaverTest {
    private val storage = DesktopStorage.inMemory()
    private val dir = Files.createTempDirectory("polylingy-saver")
    private val now = Instant.parse("2026-12-07T10:00:00Z")
    private val clock = Clock { ZonedInstant(now, TimeZone.UTC) }
    private val app = AppVersion(0, 9, 0)
    private val id = Uuid.random()
    private val oldTopic = Uuid.random()
    private val newTopic = Uuid.random()

    private fun json(version: Int, withNew: Boolean) = """{ "id": "$id", "name": "Mine", "version": $version, "topics": [ { "id": "$oldTopic", "title": "T", "exercises": [ { "id": "${Uuid.random()}", "type": "gaps", "items": [ { "text": "{{x}}" } ] } ] }
        ${if (withNew) """, { "id": "$newTopic", "title": "New", "exercises": [ { "id": "${Uuid.random()}", "type": "gaps", "items": [ { "text": "{{y}}" } ] } ] }""" else ""} ] }"""

    /** The server: the catalog's course, and the AI that adds to it (version 1 becomes 2 with the new topic). */
    private inner class Server : CatalogApi, AiApi {
        var latest = PublishedCourse(id, 1, "h1", AppVersion(0, 8, 11), json(1, false))
        val added = mutableListOf<String>()
        var failWith: AiProblem? = null
        var wrongHash = false
        override fun list() = listOf(CatalogEntry(id, "Mine", latest.version, AppVersion(0, 8, 11)))
        override fun course(id: Uuid) = latest
        override fun files(id: Uuid, progress: (Float) -> Unit): Map<String, ByteArray> = emptyMap()
        override fun presets(token: String) = emptyList<AiPreset>()
        override fun topicDraft(token: String, query: TopicDraftQuery): TopicDraftReply = error("not used")
        override fun addTopic(token: String, courseId: Uuid, unitId: Uuid?, baseHash: String, topicJson: String): TopicAdded {
            failWith?.let { throw AiException(it) }
            if (baseHash != latest.hash) throw AiException(AiProblem.COURSE_CHANGED)
            added += topicJson
            latest = PublishedCourse(id, latest.version + 1, if (wrongHash) "other" else "h${latest.version + 1}", AppVersion(0, 8, 11), json(latest.version + 1, true))
            return TopicAdded(latest.version, "h${latest.version}", newTopic)
        }
    }

    private val server = Server()
    private val courseService = CourseService(storage.courses, storage.courseSettings, clock, app)
    private val courseLibrary = CourseLibrary(storage.courses, courseService, FileImageStore(dir.resolve("images")), { error("no network") }, CourseArchive, clock)
    private val library = Library(server, storage.courses, LibraryCourseInstaller(storage.courses, courseLibrary), storage.myCourses, app, { now })
    private val saver = TopicSaver(AiGateway(server, { "tok" }, { now }), server, library, storage.courses)

    private val draft = AiGateway(object : AiApi by server {
        override fun topicDraft(token: String, query: TopicDraftQuery) =
            TopicDraftReply("""{"title":"New","exercises":[{"type":"gaps","items":[{"text":"{{y}}"}]}]}""", emptyList(), 5)
    }, { "tok" }, { now }).draft(id, null, "grammar", "abcd", null)

    @AfterTest fun cleanUp() { storage.close(); dir.toFile().deleteRecursively() }

    @Test fun aTopicIsAddedOnTheServerThenTheCourseOnThisDeviceIsUpdatedToThatVersion() {
        library.install(id)
        val saved = saver.add(id, null, draft, title = "Chosen title")
        assertEquals(SavedTopic(id, newTopic, 2), saved)
        assertEquals(2, storage.courses.get(id)!!.version)
        assertEquals(2, storage.courses.get(id)!!.topics.size)
        assertEquals(true, """"title":"Chosen title"""" in server.added.single())
    }

    @Test fun aCourseThatIsNewerOnTheServerIsRefusedBeforeAnythingIsSent() {
        library.install(id)
        server.latest = PublishedCourse(id, 2, "h2", AppVersion(0, 8, 11), json(2, false))
        assertEquals(AiProblem.COURSE_CHANGED, assertFailsWith<AiException> { saver.add(id, null, draft) }.problem)
        assertEquals(emptyList(), server.added)
    }

    @Test fun aCourseNotOnThisDeviceIsRefused() {
        assertEquals(AiProblem.COURSE_CHANGED, assertFailsWith<AiException> { saver.add(id, null, draft) }.problem)
    }

    @Test fun theServersRefusalReachesThePersonAndNothingChangesHere() {
        library.install(id)
        server.failWith = AiProblem.NOT_YOURS
        assertEquals(AiProblem.NOT_YOURS, assertFailsWith<AiException> { saver.add(id, null, draft) }.problem)
        assertEquals(1, storage.courses.get(id)!!.version)
    }

    @Test fun aVersionWhoseHashIsNotTheOneTheServerAnsweredIsReported() {
        library.install(id)
        server.wrongHash = true
        assertEquals(AiProblem.NOT_SAVED, assertFailsWith<AiException> { saver.add(id, null, draft) }.problem)
    }
}
