package com.polylingy.server

import com.polylingy.core.sync.RawEvent
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What only the real server can be asked: other learners, limits, the form of errors, many pushes at once. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["polylingy.auth.dev-login=true"])
class JournalApiTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:16")
    }

    @LocalServerPort private var port = 0
    private val http = HttpClient.newHttpClient()

    private fun call(method: String, path: String, body: String? = null, token: String? = null, headers: Map<String, String> = sync()): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI("http://localhost:$port/api/v1$path")).method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
        if (body != null) b.header("Content-Type", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        headers.forEach(b::header)
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun sync(client: Instant = Instant.now(), protocol: String = "1") = mapOf("X-Polylingy-Protocol" to protocol, "X-Client-Time" to client.toString())

    private fun user(): String {
        val r = call("POST", "/auth/dev", """{"email":"${UUID.randomUUID()}@example.com","deviceId":"${UUID.randomUUID()}"}""", headers = emptyMap())
        return Regex(""""sessionToken":"([^"]+)"""").find(r.body())!!.groupValues[1]
    }

    private fun event(course: UUID = UUID.randomUUID()): String =
        """{"eventId":"${UUID.randomUUID()}","deviceId":"${UUID.randomUUID()}","occurredAt":"2026-12-03T10:00:00+03:00[Europe/Moscow]","schemaVersion":2,""" +
            """"event":{"type":"AnswerSubmitted","courseId":"$course","topicId":"${UUID.randomUUID()}","exerciseId":"${UUID.randomUUID()}","courseVersion":1,"response":{"type":"Blanks","answers":["a"]},"results":["CORRECT"]}}"""

    private fun push(token: String, events: List<String>) =
        call("POST", "/sync/events", """{"events":[${events.joinToString(",") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }}]}""", token)

    private fun pullCount(token: String): Int = Regex(""""seq":""").findAll(call("GET", "/sync/events?after=0&limit=1000", token = token).body()).count()

    @Test fun aLearnerNeverSeesTheJournalOfAnother() {
        val a = user(); val b = user()
        assertEquals(200, push(a, listOf(event(), event())).statusCode())
        assertEquals(2, pullCount(a))
        assertEquals(0, pullCount(b))
        val sameEvent = event()
        push(a, listOf(sameEvent)); push(b, listOf(sameEvent))
        assertEquals(3, pullCount(a), "the same eventId is a new event for another learner")
        assertEquals(1, pullCount(b))
    }

    @Test fun theSyncApiNeedsASessionAndTheHeaders() {
        assertEquals(401, call("GET", "/sync/events").statusCode())
        val t = user()
        val noHeaders = call("GET", "/sync/events", token = t, headers = emptyMap())
        assertEquals(400, noHeaders.statusCode())
        val protocol = call("GET", "/sync/hello", token = t, headers = sync(protocol = "7"))
        assertEquals(400, protocol.statusCode())
        assertTrue("protocol-unsupported" in protocol.body() && "\"supported\":[1]" in protocol.body(), protocol.body())
    }

    @Test fun aClockOffByMoreThanFiveMinutesIsRefusedWithTheServersTime() {
        val t = user()
        val late = call("GET", "/sync/hello", token = t, headers = sync(Instant.now().minusSeconds(600)))
        assertEquals(409, late.statusCode())
        assertTrue(late.headers().firstValue("Content-Type").get().startsWith("application/problem+json"))
        assertTrue("clock-skew" in late.body() && "serverNow" in late.body() && "skewSeconds" in late.body(), late.body())
        assertEquals(200, call("GET", "/sync/hello", token = t, headers = sync(Instant.now().plusSeconds(120))).statusCode())
    }

    @Test fun limitsAndBadEventsAreRefusedWithAReason() {
        val t = user()
        assertEquals(413, push(t, List(1001) { event() }).statusCode())
        val bad = push(t, listOf(event(), """{"eventId":"nope"}"""))
        assertEquals(422, bad.statusCode())
        assertTrue("invalid-event" in bad.body(), bad.body())
        assertEquals(0, pullCount(t), "a refused push stores nothing")
        assertEquals(400, call("GET", "/sync/events?after=0&limit=5000", token = t).statusCode())
        assertEquals(400, call("GET", "/sync/events?after=-1", token = t).statusCode())
    }

    @Test fun manyPushesAtOnceGiveEveryEventOneNumberWithoutGaps() {
        val t = user()
        val shared = List(20) { event() }
        val pool = Executors.newFixedThreadPool(8)
        try {
            val jobs = (1..16).map { i -> pool.submit<Int> { push(t, shared + List(10) { event() }).statusCode() } }
            assertEquals(List(16) { 200 }, jobs.map { it.get() })
        } finally { pool.shutdown() }
        val body = call("GET", "/sync/events?after=0&limit=1000", token = t).body()
        val seqs = Regex(""""seq":(\d+)""").findAll(body).map { it.groupValues[1].toLong() }.toList()
        assertEquals(20 + 16 * 10, seqs.size, "each event once")
        assertEquals((1L..seqs.size).toList(), seqs, "numbers 1..N in order, no gaps")
    }
}
