package com.polylingy.client

import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.RulesSpec
import com.polylingy.core.sync.ClockSkewException
import com.polylingy.core.sync.MyCourseEntry
import com.polylingy.core.sync.RawEvent
import com.polylingy.core.sync.SettingsEntry
import com.polylingy.core.sync.UnsupportedProtocolException
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import java.util.Base64
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The two HTTP adapters of the client against a small server that answers as the real one does (the real one is in StackSyncTest). */
class HttpAdaptersTest {
    private val requests = mutableListOf<String>()
    private val headers = mutableListOf<Map<String, List<String>>>()
    private var answer: (HttpExchange) -> Pair<Int, ByteArray> = { 200 to "[]".toByteArray() }
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            requests += "${ex.requestMethod} ${ex.requestURI} ${ex.requestBody.readBytes().decodeToString()}"
            headers += ex.requestHeaders.toMap()
            val (status, body) = answer(ex)
            ex.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) ex.responseBody.use { it.write(body) }
            ex.close()
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val now = Instant.parse("2026-12-05T10:00:00Z")
    private val id = Uuid.random()

    @AfterTest fun stop() = server.stop(0)

    private fun json(text: String) = 200 to text.toByteArray()

    private fun session(protocol: Int = 1) = HttpSyncServer(base, "secret").open(protocol, now)

    @Test fun everyCallCarriesTheTokenTheProtocolAndTheClock() {
        session()
        assertEquals("GET /api/v1/sync/hello ", requests.single())
        val h = headers.single().mapKeys { it.key.lowercase() }
        assertEquals(listOf("Bearer secret"), h["authorization"])
        assertEquals(listOf("1"), h["x-polylingy-protocol"])
        assertEquals(listOf(now.toString()), h["x-client-time"])
    }

    @Test fun eventsAreSentAndPulledInPages() {
        val s = session()
        val event = RawEvent.of(com.polylingy.core.journal.EventEnvelope(id, Uuid.random(), com.polylingy.core.journal.ZonedInstant(now, kotlinx.datetime.TimeZone.UTC), event = com.polylingy.core.journal.AnswerSubmitted(Uuid.random(), Uuid.random(), Uuid.random(), 1, com.polylingy.content.Response.Blanks(listOf("a")), listOf(com.polylingy.content.ItemResult.CORRECT))))
        answer = { json("""{"accepted":1,"duplicates":0}""") }
        assertEquals(1, s.push(listOf(event)).accepted)
        assertTrue(requests.last().startsWith("POST /api/v1/sync/events "))
        val quoted = kotlinx.serialization.json.JsonPrimitive(event.json).toString()
        answer = { json("""{"events":[{"seq":5,"receivedAt":"2026-12-05T10:00:00Z","json":$quoted}],"lastSeq":5,"more":true}""") }
        val page = s.pull(2, 10)
        assertEquals("GET /api/v1/sync/events?after=2&limit=10 ", requests.last())
        assertEquals(5L, page.lastSeq)
        assertTrue(page.more)
        assertEquals(event.eventId, page.events.single().raw.eventId)
    }

    @Test fun settingsAndMyCoursesAreReadAndWritten() {
        val s = session()
        answer = { json("""[{"courseId":"$id","updatedAt":"2026-12-05T10:00:00Z","body":"{}"}]""") }
        assertEquals(id, s.settings().single().courseId)
        answer = { json("""{"courseId":"$id","updatedAt":"2026-12-05T10:00:00Z","body":"{}"}""") }
        assertEquals(RulesSpec(), s.putSettings(SettingsEntry(id, RulesSpec(), now)).rules)
        assertTrue(requests.last().startsWith("PUT /api/v1/sync/settings/$id "))
        answer = { json("""[{"courseId":"$id","present":true,"changedAt":"2026-12-05T10:00:00Z"}]""") }
        assertTrue(s.myCourses().single().present)
        answer = { json("""{"courseId":"$id","present":false,"changedAt":"2026-12-05T10:00:00Z"}""") }
        assertEquals(false, s.putMyCourse(MyCourseEntry(id, false, now)).present)
    }

    @Test fun aPublishedCourseAndItsFilesComeFromTheCatalogWithoutTheToken() {
        val s = session()
        answer = { json("""{"id":"$id","name":"X","version":3,"hash":"h","minAppVersion":"0.9.0","publishedAt":"2026-12-05T10:00:00Z","json":"{}"}""") }
        val course = s.course(id)!!
        assertEquals(3, course.version)
        assertEquals(AppVersion(0, 9, 0), course.minAppVersion)
        assertTrue(headers.last().keys.none { it.equals("authorization", true) }, "the catalog is open to everyone")
        val zip = CourseArchive.zip("""{ "name": "X", "topics": [] }""", mapOf("images/a.png" to byteArrayOf(1, 2)))
        answer = { 200 to zip }
        assertContentEquals(byteArrayOf(1, 2), s.courseFiles(id)["images/a.png"])
        answer = { 404 to ByteArray(0) }
        assertNull(s.course(id))
        assertEquals(emptyMap(), s.courseFiles(id))
        answer = { 500 to "boom".toByteArray() }
        assertEquals(500, assertFailsWith<SyncHttpException> { s.courseFiles(id) }.status)
    }

    @Test fun theAgreedErrorsBecomeTheExceptionsOfTheEngine() {
        answer = { 409 to """{"title":"clock-skew","serverNow":"2026-12-05T10:00:00Z","skewSeconds":540}""".toByteArray() }
        assertEquals(9.minutes, assertFailsWith<ClockSkewException> { session() }.skew)
        answer = { 400 to """{"title":"protocol-unsupported","supported":[2,3]}""".toByteArray() }
        assertEquals(listOf(2, 3), assertFailsWith<UnsupportedProtocolException> { session() }.supported)
        answer = { 401 to "no".toByteArray() }
        assertEquals(401, assertFailsWith<SyncHttpException> { session() }.status)
        answer = { 502 to """{"title":"something"}""".toByteArray() }
        assertEquals(502, assertFailsWith<SyncHttpException> { session() }.status)
    }

    @Test fun signingInListingAndEndingSessionsOverHttp() {
        val api = HttpAccountApi(base)
        val device = Uuid.random()
        answer = { json("""{"userId":"u1","sessionId":"s1","sessionToken":"tok"}""") }
        val me = api.signInDev("Ann@Example.com", device, "Laptop")
        assertEquals(AccountSession("u1", "tok", "ann@example.com"), me)
        assertTrue(requests.last().startsWith("POST /api/v1/auth/dev "))
        answer = { json("""[{"id":"s1","deviceId":"d","deviceName":"Laptop","createdAt":"2026-12-05T09:00:00Z","lastUsedAt":"2026-12-05T10:00:00Z","current":true}]""") }
        assertEquals(listOf(DeviceSession("s1", "Laptop", now, true)), api.devices("tok"))
        answer = { 204 to ByteArray(0) }
        api.revoke("tok", "s2")
        assertEquals("DELETE /api/v1/sessions/s2 ", requests.last())
        api.signOutEverywhere("tok")
        assertEquals("DELETE /api/v1/sessions ", requests.last())
        answer = { 401 to "no".toByteArray() }
        assertEquals(401, assertFailsWith<SyncHttpException> { api.devices("bad") }.status)
        answer = { 500 to "down".toByteArray() }
        assertTrue(assertFailsWith<AccountException> { api.devices("tok") }.unreachable)
        answer = { 422 to "bad".toByteArray() }
        assertEquals(false, assertFailsWith<AccountException> { api.devices("tok") }.unreachable)
        server.stop(0)
        assertTrue(assertFailsWith<AccountException> { api.devices("tok") }.unreachable)
        api.close()
    }

    @Test fun theCatalogListIsReadPageByPage() {
        val other = Uuid.random()
        var page = 0
        answer = {
            page++
            if (page == 1) json("""{"courses":[{"id":"$id","name":"A","version":2,"minAppVersion":"0.8.11"}],"next":"$id"}""")
            else json("""{"courses":[{"id":"$other","name":"B","version":1,"minAppVersion":"0.9.0"}],"next":null}""")
        }
        HttpCatalogApi(base).use { api ->
            assertEquals(listOf("A", "B"), api.list().map { it.name })
        }
        assertTrue(requests.last().contains("after=$id"), requests.last())
    }

    @Test fun theCoversOfManyCoursesComeInOneRequestAndTheListNamesThem() {
        val name = "b".repeat(64) + ".png"; val other = Uuid.random()
        answer = { json("""{"courses":[{"id":"$id","name":"A","version":2,"minAppVersion":"0.9.3","cover":"$name"},{"id":"$other","name":"B","version":1,"minAppVersion":"0.9.3","cover":null}],"next":null}""") }
        HttpCatalogApi(base).use { api ->
            assertEquals(listOf(name, null), api.list().map { it.cover })
            answer = { json("""{"$id":{"cover":"$name","data":"${Base64.getEncoder().encodeToString(byteArrayOf(7, 8, 9))}"}}""") }
            val covers = api.covers(listOf(id, other))
            assertTrue(requests.last().startsWith("GET /api/v1/catalog/covers?ids=$id,$other "), requests.last())
            assertContentEquals(byteArrayOf(7, 8, 9), covers.getValue(id).bytes)
            assertEquals(name, covers.getValue(id).name)
            answer = { 500 to "x".toByteArray() }
            assertTrue(assertFailsWith<AccountException> { api.covers(listOf(id)) }.unreachable)
        }
    }

    @Test fun aCatalogCourseItsFilesAndTheErrorsOfTheCatalog() {
        HttpCatalogApi(base).use { api ->
            answer = { json("""{"id":"$id","name":"X","version":3,"hash":"h","minAppVersion":"0.9.0","json":"{}"}""") }
            assertEquals(3, api.course(id)!!.version)
            answer = { 404 to ByteArray(0) }
            assertNull(api.course(id))
            assertTrue(api.files(id) {}.isEmpty())
            answer = { 500 to "x".toByteArray() }
            assertTrue(assertFailsWith<AccountException> { api.course(id) }.unreachable)
            assertTrue(assertFailsWith<AccountException> { api.files(id) {} }.unreachable)
            assertTrue(assertFailsWith<AccountException> { api.list() }.unreachable)
            answer = { 403 to "x".toByteArray() }
            assertEquals(false, assertFailsWith<AccountException> { api.course(id) }.unreachable)
        }
    }

    @Test fun theFilesOfACourseComeOutOfItsArchiveWithProgress() {
        val zip = CourseArchive.zip("{}", mapOf("images/a.png" to byteArrayOf(1, 2, 3)))
        answer = { 200 to zip }
        val seen = mutableListOf<Float>()
        HttpCatalogApi(base).use { api -> assertContentEquals(byteArrayOf(1, 2, 3), api.files(id) { seen += it }.getValue("images/a.png")) }
        assertTrue(seen.isEmpty() || seen.last() <= 1f)
    }

    @Test fun anUnreachableCatalogIsReportedAsSuch() {
        val dead = HttpCatalogApi("http://127.0.0.1:1")
        dead.use { assertTrue(assertFailsWith<AccountException> { it.list() }.unreachable) }
    }

    @Test fun signingInWithGoogleSendsTheTokenAndShowsTheEmailOfTheToken() {
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"email":"ana@gmail.com"}""".toByteArray())
        answer = { json("""{"userId":"u-1","sessionId":"${Uuid.random()}","sessionToken":"tok"}""") }
        val api = HttpAccountApi(base)
        val session = api.signInWithGoogle("h.$payload.s", id, "My PC")
        assertEquals(AccountSession("u-1", "tok", "ana@gmail.com"), session)
        assertTrue(requests.last().startsWith("POST /api/v1/auth/google "), requests.last())
        assertContains(requests.last(), "\"idToken\":\"h.$payload.s\"")
        answer = { 401 to """{"title":"invalid-token"}""".toByteArray() }
        assertContains(assertFailsWith<AccountException> { api.signInWithGoogle("x", id, "d") }.message!!, "didn't accept")
        answer = { 404 to """{"title":"not-found"}""".toByteArray() }
        assertContains(assertFailsWith<AccountException> { api.signInWithGoogle("x", id, "d") }.message!!, "doesn't accept Google")
        api.close()
    }
}
