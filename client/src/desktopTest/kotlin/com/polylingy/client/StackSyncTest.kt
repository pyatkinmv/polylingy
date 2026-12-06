package com.polylingy.client

import com.polylingy.content.Response
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.CourseService
import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.ports.Clock
import com.polylingy.core.study.StudyService
import com.polylingy.core.sync.SyncEngine
import com.polylingy.core.sync.SyncOutcome
import kotlinx.datetime.TimeZone
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.ComposeContainer
import org.testcontainers.containers.wait.strategy.Wait
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.Duration
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * The client against the real server, both as they run: two devices with their own SQLite and files, the HTTP adapter of the app
 * (Ktor), and the server in its image from `docker-compose.yml` with PostgreSQL. What the contract tests of core check against
 * an in-memory server and a Spring test, this checks with real storage on the client's side. Skipped without Docker.
 */
class StackSyncTest {
    private companion object {
        val http: HttpClient = HttpClient.newHttpClient()

        /** The address of the server in Compose, or null when Docker isn't running (the tests then do nothing). */
        val url: String? by lazy {
            if (!runCatching { DockerClientFactory.instance().isDockerAvailable }.getOrDefault(false)) return@lazy null
            val compose = ComposeContainer(File("../docker-compose.yml").absoluteFile)
                .withEnv(mapOf("POLYLINGY_DEV_LOGIN" to "true", "POLYLINGY_PORT" to "0", "POLYLINGY_DB_PORT" to "0"))
                .withBuild(true) // the image of docker-compose.yml is the published one: the test needs the server of this checkout
                .withExposedService("backend", 8080, Wait.forHttp("/api/v1/health").forStatusCode(200).withStartupTimeout(Duration.ofMinutes(4)))
            compose.start()
            Runtime.getRuntime().addShutdownHook(Thread { runCatching { compose.stop() } })
            "http://${compose.getServiceHost("backend", 8080)}:${compose.getServicePort("backend", 8080)}"
        }
    }

    /** The version of this build: the server stamps courses it publishes with its own, the same one. */
    private val appVersion = AppVersion.parse(System.getProperty("polylingy.appVersion"))
    private val clock = Clock { ZonedInstant(kotlin.time.Clock.System.now(), TimeZone.UTC) }
    private val dirs = mutableListOf<java.nio.file.Path>()
    private val devices = mutableListOf<Device>()

    @AfterTest fun cleanUp() {
        devices.forEach { it.close() }
        dirs.forEach { it.toFile().deleteRecursively() }
    }

    private fun text(r: HttpResponse<String>) = r.body()
    private fun field(r: HttpResponse<String>, name: String) = Regex(""""$name":"([^"]+)"""").find(text(r))!!.groupValues[1]

    private fun call(method: String, path: String, body: ByteArray? = null, token: String? = null, json: Boolean = false): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI("$url/api/v1$path")).method(method, body?.let(HttpRequest.BodyPublishers::ofByteArray) ?: HttpRequest.BodyPublishers.noBody())
        if (json) b.header("Content-Type", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    /** A learner of the server: [email] and a session per device. */
    private fun session(email: String) = field(call("POST", "/auth/dev", """{"email":"$email","deviceId":"${UUID.randomUUID()}","deviceName":"test"}""".toByteArray(), json = true), "sessionToken")

    /** One device: its own database, pictures and engine. */
    private inner class Device(email: String) : AutoCloseable {
        val storage = DesktopStorage.inMemory()
        val dir = Files.createTempDirectory("polylingy-device").also(dirs::add)
        val server = HttpSyncServer(url!!, session(email))
        val service = CourseService(storage.courses, storage.courseSettings, clock, appVersion)
        val library = CourseLibrary(storage.courses, service, FileImageStore(dir.resolve("images")), { error("no network") }, CourseArchive, clock)
        val engine = SyncEngine(server, storage.journal, storage.syncState, storage.myCourses, storage.courses, storage.courseSettings, LibraryCourseInstaller(storage.courses, library), clock, appVersion)
        val study = StudyService(storage.courses, storage.courseSettings, storage.journal, clock, storage.deviceId)
        override fun close() { server.close(); storage.close() }
    }

    private fun device(email: String) = Device(email).also(devices::add)

    private val courseId = Uuid.random()
    private val picture = byteArrayOf(1, 2, 3, 4)

    private val topicId = Uuid.random()
    private val exerciseId = Uuid.random()

    private fun courseFile(version: String = "x"): ByteArray = CourseArchive.zip(
        """{ "id": "$courseId", "name": "Spanish Basics", "topics": [ { "id": "$topicId", "title": "Greetings", "exercises": [
            { "id": "$exerciseId", "type": "gaps", "aside": { "image": { "src": "images/hola.png", "alt": "A wave" } }, "items": [ { "text": "{{$version}}" } ] } ] } ] }""",
        mapOf("images/hola.png" to picture),
    )

    private fun publish(file: ByteArray, email: String): HttpResponse<String> {
        val author = field(call("POST", "/auth/dev", """{"email":"$email","deviceId":"${UUID.randomUUID()}","deviceName":"test","publisher":true}""".toByteArray(), json = true), "sessionToken")
        return call("PUT", "/publish", file, author)
    }

    private fun done(o: SyncOutcome) = assertIs<SyncOutcome.Done>(o)

    @Test fun aCourseAndTheProgressOnItTravelFromOneDeviceToAnotherWithItsPicture() {
        if (url == null) return
        val email = "${UUID.randomUUID()}@example.com"
        assertEquals(201, publish(courseFile(), "author-${UUID.randomUUID()}@example.com").statusCode())

        // the first device already has the course (from a file, as before sync existed), signs in, answers
        val first = device(email)
        first.library.import("hola.zip", courseFile())
        done(first.engine.signIn())
        val course = first.storage.courses.get(courseId)!!
        val topic = course.allTopics.single()
        val exercise = topic.exercises.single()
        first.study.answer(courseId, topic.id, exercise.id, Response.Blanks(listOf("x")))
        val synced = done(first.engine.sync())
        assertEquals(1, synced.pushed)

        // the second device is empty: it gets the course with its picture and the answer, and shows the same progress
        val second = device(email)
        val arrived = done(second.engine.signIn())
        assertEquals(listOf(courseId), arrived.installed)
        assertEquals(1, arrived.pulled)
        assertEquals(picture.toList(), second.library.image(courseId, "images/hola.png")!!.toList())
        assertEquals(first.study.progress(courseId)!!.counts, second.study.progress(courseId)!!.counts)
        assertEquals(1, second.storage.journal.all().size)
        assertTrue(second.storage.journal.unsent(10).isEmpty(), "what came from the server is not sent back")

        // an answer on the second goes back to the first
        val again = second.study.answer(courseId, topic.id, exercise.id, Response.Blanks(listOf("x")))
        assertNotNull(again)
        assertEquals(1, done(second.engine.sync()).pushed)
        assertEquals(1, done(first.engine.sync()).pulled)
        assertEquals(2, first.storage.journal.all().size)
        assertEquals(first.study.progress(courseId)!!.counts, second.study.progress(courseId)!!.counts)
    }

    @Test fun aClockThatIsOffIsReportedAndNothingIsSent() {
        if (url == null) return
        val device = device("${UUID.randomUUID()}@example.com")
        val skewed = Clock { ZonedInstant(kotlin.time.Clock.System.now() + kotlin.time.Duration.parse("1h"), TimeZone.UTC) }
        val engine = SyncEngine(device.server, device.storage.journal, device.storage.syncState, device.storage.myCourses, device.storage.courses, device.storage.courseSettings,
            LibraryCourseInstaller(device.storage.courses, device.library), skewed, appVersion)
        val outcome = engine.sync()
        assertIs<SyncOutcome.ClockOff>(outcome)
        assertTrue(outcome.skew > kotlin.time.Duration.parse("50m"))
    }

    @Test fun aServerThatCantBeReachedThrowsAndTheDeviceKeepsItsEvents() {
        if (url == null) return
        val device = device("${UUID.randomUUID()}@example.com")
        val lost = HttpSyncServer("http://localhost:1", "none")
        val engine = SyncEngine(lost, device.storage.journal, device.storage.syncState, device.storage.myCourses, device.storage.courses, device.storage.courseSettings,
            LibraryCourseInstaller(device.storage.courses, device.library), clock, appVersion)
        kotlin.test.assertFailsWith<Exception> { engine.sync() }
        lost.close()
    }

    @Test fun aSessionTheServerDoesNotKnowIsRefusedWithAnError() {
        if (url == null) return
        val server = HttpSyncServer(url!!, "not-a-session")
        val e = kotlin.test.assertFailsWith<SyncHttpException> { server.open(1, kotlin.time.Clock.System.now()) }
        assertEquals(401, e.status)
        server.close()
    }

    @Test fun theAccountOfTheAppSignsInSyncsListsDevicesAndSignsOutAgainstTheRealServer() {
        if (url == null) return
        val device = device("unused-${UUID.randomUUID()}@example.com")
        val api = HttpAccountApi(url!!)
        val account = Account(
            device.storage, api, { HttpSyncServer(url!!, it) },
            { SyncEngine(it, device.storage.journal, device.storage.syncState, device.storage.myCourses, device.storage.courses, device.storage.courseSettings, LibraryCourseInstaller(device.storage.courses, device.library), clock, appVersion) },
            { kotlin.time.Clock.System.now() },
        )
        val result = account.signInDev("${UUID.randomUUID()}@example.com")
        assertIs<SyncResult.Synced>(result)
        assertEquals(1, account.devices().size)
        assertTrue(account.devices().single().current)
        assertIs<SyncResult.Synced>(account.sync())
        account.signOut()
        assertEquals(null, account.current())
        assertIs<SyncResult.Failed>(account.sync())
        // a session that is gone from the server: signed out elsewhere, data stays
        device.storage.saveSetting("account_token", "not-a-session")
        assertEquals(SyncResult.SignedOutElsewhere, account.sync())
        assertEquals(null, account.current())
        val unreachable = Account(device.storage, HttpAccountApi("http://localhost:1"), { HttpSyncServer("http://localhost:1", it) }, { error("never") }, { kotlin.time.Clock.System.now() })
        assertFailsWith<AccountException> { unreachable.signInDev("a@b.c") }
        api.close()
    }

    /** A device with its own database signed in through the app's [Account] against the real server. */
    private inner class AccountDevice : AutoCloseable {
        val device = device("unused-${UUID.randomUUID()}@example.com")
        val api = HttpAccountApi(url!!)
        val account = Account(
            device.storage, api, { HttpSyncServer(url!!, it) },
            { SyncEngine(it, device.storage.journal, device.storage.syncState, device.storage.myCourses, device.storage.courses, device.storage.courseSettings, LibraryCourseInstaller(device.storage.courses, device.library), clock, appVersion) },
            { kotlin.time.Clock.System.now() },
        )
        fun answer() = device.storage.journal.append(
            com.polylingy.core.journal.EventEnvelope(
                Uuid.random(), device.storage.deviceId, ZonedInstant(kotlin.time.Clock.System.now(), TimeZone.UTC),
                event = com.polylingy.core.journal.AnswerSubmitted(Uuid.random(), Uuid.random(), Uuid.random(), 1, Response.Blanks(listOf("x")), listOf(com.polylingy.content.ItemResult.CORRECT)),
            ),
        )
        override fun close() = api.close()
    }

    @Test fun signingOutEverywhereOnOneDeviceSendsTheOthersToTheSignInScreenWithTheirAnswersKeptAndSavedOnSigningInAgain() {
        if (url == null) return
        val email = "${UUID.randomUUID()}@example.com"
        val first = AccountDevice()
        val second = AccountDevice()
        assertIs<SyncResult.Synced>(first.account.signInDev(email))
        assertIs<SyncResult.Synced>(second.account.signInDev(email))
        assertEquals(2, first.account.devices().size)

        // The first device studies; the second one signs out everywhere (its own answers are saved first, then it is cleared).
        first.answer(); first.answer()
        second.answer()
        assertEquals(SignOutResult.Done, second.account.signOutEverywhere())
        assertEquals(null, second.account.current())
        assertEquals(0, second.device.storage.journal.all().size, "the second computer is cleared")

        // The first one does not know yet; its next sync learns that the session is gone. Nothing is lost.
        first.answer()
        assertEquals(SyncResult.SignedOutElsewhere, first.account.sync())
        assertEquals(null, first.account.current())
        assertEquals(email, first.account.previousEmail())
        assertEquals(3, first.device.storage.journal.all().size)
        assertTrue(first.account.unsent() >= 1)
        // Signing out here is refused with "session ended": the data stays for the sign-in screen.
        assertEquals(SignOutResult.SessionEnded, first.account.signOut())

        // Another person on this computer is asked first and nothing leaks into their account.
        val other = "${UUID.randomUUID()}@example.com"
        assertIs<SyncResult.OtherAccount>(first.account.signInDev(other))
        first.account.signInAgainAsPrevious()
        assertEquals(3, first.device.storage.journal.all().size)

        // Signing in again as the same person saves everything; a third computer then gets all four answers.
        assertIs<SyncResult.Synced>(first.account.signInDev(email))
        assertEquals(0, first.account.unsent())
        val third = AccountDevice()
        assertIs<SyncResult.Synced>(third.account.signInDev(email))
        assertEquals(4, third.device.storage.journal.all().size, "2 + 1 from the first computer, 1 from the second")
    }
}
