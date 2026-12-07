package com.polylingy.server

import com.polylingy.server.ai.AiRetention
import com.polylingy.server.ai.ModelReply
import com.polylingy.server.ai.ModelRequest
import com.polylingy.server.ai.ModelTimeout
import com.polylingy.server.ai.ModelUnavailable
import com.polylingy.server.ai.TopicModel
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.jdbc.core.simple.JdbcClient
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the model does in these tests: the next answers are queued by the test; the requests it received are kept. */
class FakeTopicModel : TopicModel {
    val received = mutableListOf<ModelRequest>()
    val queue = ArrayDeque<() -> ModelReply>()
    override fun generate(request: ModelRequest): ModelReply {
        received += request
        return (queue.removeFirstOrNull() ?: error("the test queued no answer"))()
    }
}

@TestConfiguration
class FakeModelConfig {
    @Bean @Primary fun fakeModel() = FakeTopicModel()
}

/** The topic drafts against the real server and database, with a model the test controls: access, limits, quota, retry, replay, retention. */
@Testcontainers(disabledWithoutDocker = true)
@Import(FakeModelConfig::class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["polylingy.auth.dev-login=true", "polylingy.files.dir=build/test-files-ai", "polylingy.ai.daily-limit=3", "polylingy.ai.global-daily-limit=1000"],
)
class AiApiTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:16")
    }

    @LocalServerPort private var port = 0
    @Autowired private lateinit var model: FakeTopicModel
    @Autowired private lateinit var db: JdbcClient
    @Autowired private lateinit var retention: AiRetention
    private val http = HttpClient.newHttpClient()

    private fun call(method: String, path: String, body: String? = null, token: String? = null, binary: ByteArray? = null): HttpResponse<ByteArray> {
        val publisher = binary?.let(HttpRequest.BodyPublishers::ofByteArray) ?: body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody()
        val b = HttpRequest.newBuilder(URI("http://localhost:$port/api/v1$path")).method(method, publisher)
        if (body != null) b.header("Content-Type", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray())
    }

    private fun text(r: HttpResponse<ByteArray>) = String(r.body())
    private fun field(r: HttpResponse<ByteArray>, name: String) = Regex(""""$name":"([^"]+)"""").find(text(r))!!.groupValues[1]

    private class Person(val token: String, val id: UUID)

    private fun person(ai: Boolean = true, publisher: Boolean = true): Person {
        val r = call("POST", "/auth/dev", """{"email":"${UUID.randomUUID()}@example.com","deviceId":"${UUID.randomUUID()}","publisher":$publisher,"ai":$ai}""")
        val me = db.sql("SELECT user_id FROM sessions WHERE id = :s").param("s", UUID.fromString(field(r, "sessionId"))).query(UUID::class.java).single()
        return Person(field(r, "sessionToken"), me)
    }

    private val unitId = UUID.randomUUID()

    private fun publishCourse(owner: Person): UUID {
        val id = UUID.randomUUID()
        val json = """{ "id": "$id", "name": "My English", "units": [ { "id": "$unitId", "title": "Tenses", "topics": [ { "id": "${UUID.randomUUID()}", "title": "A",
            "exercises": [ { "id": "${UUID.randomUUID()}", "type": "gaps", "items": [ { "text": "{{x}}" } ] } ] } ] } ] }"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry("course.json")); z.write(json.toByteArray()); z.closeEntry() }
        assertEquals(201, call("PUT", "/publish", token = owner.token, binary = out.toByteArray()).statusCode())
        return id
    }

    @BeforeTest fun reset() {
        model.received.clear(); model.queue.clear()
        db.sql("DELETE FROM ai_requests").update()
        db.sql("DELETE FROM ai_presets").update()
        db.sql("INSERT INTO ai_presets(slug, title, description, prompt, model, thinking_budget) VALUES ('grammar', 'Grammar', 'English grammar', 'THE PRESET', 'fake-model', 1024)").update()
        db.sql("INSERT INTO ai_presets(slug, title, prompt, model, enabled) VALUES ('off', 'Off', 'x', 'm', false)").update()
    }

    private val goodTopic = """{"title":"Since or for?","explanation":{"format":"blocks","blocks":[{"type":"text","text":"Use **since** for a point in time."}]},"exercises":[
        {"type":"gaps","instruction":"Complete.","items":[{"text":"She has worked here {{since}} 2019."}]},
        {"type":"choice","instruction":"Choose.","items":[{"text":"I have lived here {{for}} years.","options":["for","since"]}]},
        {"type":"order","instruction":"Order.","items":[{"answer":"We have waited since noon."}]}]}"""
    private val brokenTopic = """{"title":"T","explanation":{"format":"blocks","blocks":[{"type":"text","text":"x"}]},"exercises":[{"type":"gaps","instruction":"c","items":[{"text":"no blank here"}]}]}"""

    private fun reply(text: String) = { ModelReply(text, 900, 1500, 300) }

    private fun draft(who: Person, course: UUID, key: UUID = UUID.randomUUID(), selection: String = "She has been working there since 2019.", extra: String = "", preset: String = "grammar") =
        call("POST", "/ai/topic-drafts", """{"requestId":"$key","courseId":"$course","unitId":"$unitId","presetId":"$preset","selection":{"text":"$selection"}$extra}""", who.token)

    @Test fun aDraftComesBackWithTheTopicTheWarningsAndTheRemainingQuota() {
        val me = person(); val course = publishCourse(me)
        model.queue += reply(goodTopic)
        val r = draft(me, course, extra = ""","context":"I mix them up"""")
        assertEquals(200, r.statusCode(), text(r))
        assertTrue(""""title":"Since or for?"""" in text(r) && """"warnings":["only 3 exercises"]""" in text(r) && """"remainingToday":2""" in text(r), text(r))
        val sent = model.received.single()
        assertEquals("THE PRESET", sent.system); assertEquals("fake-model", sent.model); assertEquals(1024, sent.thinkingBudget)
        val asked = sent.turns.single().text
        assertTrue("Course: My English" in asked && "Unit: Tenses" in asked && "She has been working there since 2019." in asked && "I mix them up" in asked, asked)
        val row = db.sql("SELECT status, attempts, input_tokens, output_tokens, thinking_tokens FROM ai_requests").query { rs, _ -> listOf(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)) }.single()
        assertEquals(listOf("ok", 1, 900, 1500, 300), row)
    }

    @Test fun thePresetsAreListedForSomeoneWhoMayUseTheAi() {
        val r = call("GET", "/ai/presets", token = person().token)
        assertEquals(200, r.statusCode()); assertEquals("""[{"id":"grammar","title":"Grammar","description":"English grammar"}]""", text(r))
        assertEquals(403, call("GET", "/ai/presets", token = person(ai = false).token).statusCode())
        assertEquals(401, call("GET", "/ai/presets").statusCode())
    }

    @Test fun withoutTheFlagThereIsNoModelCallAndNoRow() {
        val me = person(ai = false); val course = publishCourse(me)
        assertEquals(403, draft(me, course).statusCode())
        assertTrue(model.received.isEmpty())
        assertEquals(0, db.sql("SELECT count(*) FROM ai_requests").query(Int::class.java).single())
    }

    @Test fun theSelectionAndTheOtherTextsHaveTheirLimits() {
        val me = person(); val course = publishCourse(me)
        assertEquals(400, draft(me, course, selection = "ab").statusCode())
        assertEquals(400, draft(me, course, selection = "   a   ").statusCode())
        assertEquals(413, draft(me, course, selection = "a".repeat(501)).statusCode())
        assertEquals(413, draft(me, course, extra = ""","context":"${"c".repeat(501)}"""").statusCode())
        assertEquals(413, draft(me, course, extra = ""","previous":{"topic":$goodTopic,"note":"${"n".repeat(301)}"}""").statusCode())
        assertEquals(400, draft(me, course, extra = ""","previous":{"topic":"not a topic"}""").statusCode())
        assertTrue(model.received.isEmpty())
        model.queue += reply(goodTopic)
        assertEquals(200, draft(me, course, selection = "abc").statusCode())
    }

    @Test fun onlyTheOwnersCourseAndARealUnitAndAnEnabledPresetAreAcceptedAndSomeoneElsesCourseIsForbidden() {
        val me = person(); val course = publishCourse(me); val other = person()
        assertEquals(403, draft(other, course).statusCode())
        assertEquals(404, draft(me, UUID.randomUUID()).statusCode())
        assertEquals(404, draft(me, course, preset = "off").statusCode())
        assertEquals(404, draft(me, course, preset = "nope").statusCode())
        assertEquals(404, call("POST", "/ai/topic-drafts", """{"requestId":"${UUID.randomUUID()}","courseId":"$course","unitId":"${UUID.randomUUID()}","presetId":"grammar","selection":{"text":"abcd"}}""", me.token).statusCode())
        assertTrue(model.received.isEmpty())
    }

    @Test fun anAnswerThatFailsTheChecksGoesBackToTheModelOnceWithTheProblems() {
        val me = person(); val course = publishCourse(me)
        model.queue += reply(brokenTopic); model.queue += reply(goodTopic)
        val r = draft(me, course)
        assertEquals(200, r.statusCode(), text(r))
        assertEquals(2, model.received.size)
        val turns = model.received[1].turns
        assertEquals(listOf(false, true, false), turns.map { it.fromModel })
        assertTrue("The topic was not accepted" in turns[2].text && "topic.exercises[0]" in turns[2].text, turns[2].text)
        assertEquals(2, db.sql("SELECT attempts FROM ai_requests").query(Int::class.java).single())
    }

    @Test fun twoFailedAnswersAreAnErrorAndStillCountAgainstTheQuota() {
        val me = person(); val course = publishCourse(me)
        model.queue += reply(brokenTopic); model.queue += reply(brokenTopic)
        val r = draft(me, course)
        assertEquals(422, r.statusCode()); assertTrue("draft-invalid" in text(r) && "problems" in text(r), text(r))
        assertEquals(2, model.received.size)
        assertEquals(listOf("invalid"), db.sql("SELECT status FROM ai_requests").query(String::class.java).list())
    }

    @Test fun theModelsOwnFailuresAreNotCountedAgainstThePerson() {
        val me = person(); val course = publishCourse(me)
        model.queue += { throw ModelTimeout() }; model.queue += { throw ModelUnavailable("down") }
        assertEquals(504, draft(me, course).statusCode())
        assertEquals(502, draft(me, course).statusCode())
        assertEquals(listOf("timeout", "unavailable"), db.sql("SELECT status FROM ai_requests ORDER BY status").query(String::class.java).list())
        repeat(3) { model.queue += reply(goodTopic); assertEquals(200, draft(me, course).statusCode()) }
        model.queue += reply(goodTopic)
        val over = draft(me, course)
        assertEquals(429, over.statusCode()); assertTrue("quota-exceeded" in text(over), text(over))
        assertEquals(1, model.queue.size)
    }

    @Test fun theSameRequestKeyIsAnsweredOnceAndCountedOnce() {
        val me = person(); val course = publishCourse(me); val key = UUID.randomUUID()
        model.queue += reply(goodTopic)
        val first = draft(me, course, key)
        val second = draft(me, course, key)
        assertEquals(200, second.statusCode())
        assertEquals(1, model.received.size)
        assertEquals(1, db.sql("SELECT count(*) FROM ai_requests").query(Int::class.java).single())
        assertTrue(""""remainingToday":2""" in text(first) && """"remainingToday":2""" in text(second))
        assertEquals(text(first), text(second))
    }

    @Test fun aKeyOfAnUnansweredRequestCannotBeUsedAgain() {
        val me = person(); val course = publishCourse(me); val key = UUID.randomUUID()
        model.queue += { throw ModelUnavailable("down") }
        assertEquals(502, draft(me, course, key).statusCode())
        assertEquals(409, draft(me, course, key).statusCode())
    }

    @Test fun regeneratingSendsThePreviousDraftAndTheNote() {
        val me = person(); val course = publishCourse(me)
        model.queue += reply(goodTopic)
        assertEquals(200, draft(me, course, extra = ""","previous":{"topic":$goodTopic,"note":"make it easier"}""").statusCode())
        val asked = model.received.single().turns.single().text
        assertTrue("Previous draft of the topic" in asked && "Since or for?" in asked && "changes it as the learner asks: make it easier" in asked, asked)
    }

    @Test fun theTextsOfOldRequestsAreEmptiedAndTheRowsStay() {
        val me = person(); val course = publishCourse(me)
        model.queue += reply(goodTopic); model.queue += reply(goodTopic)
        draft(me, course); draft(me, course)
        db.sql("UPDATE ai_requests SET created_at = now() - interval '31 days' WHERE id = (SELECT id FROM ai_requests LIMIT 1)").update()
        assertEquals(1, retention.purge())
        assertEquals(1, db.sql("SELECT count(*) FROM ai_requests WHERE request_text IS NULL AND response_text IS NULL").query(Int::class.java).single())
        assertEquals(2, db.sql("SELECT count(*) FROM ai_requests").query(Int::class.java).single())
        assertEquals(0, retention.purge())
        assertNull(db.sql("SELECT request_text FROM ai_requests WHERE request_text IS NULL LIMIT 1").query(String::class.java).optional().orElse(null))
    }
}
