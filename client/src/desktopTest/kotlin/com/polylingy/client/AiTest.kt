package com.polylingy.client

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The client side of the AI: what is sent, how the answers and the failures are read, and the limits checked before anything is sent. */
class AiTest {
    private val requests = mutableListOf<String>()
    private val tokens = mutableListOf<String?>()
    private var status = 200
    private var answer = "[]"
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            requests += "${ex.requestMethod} ${ex.requestURI.path} ${ex.requestBody.readBytes().decodeToString()}"
            tokens += ex.requestHeaders.getFirst("Authorization")
            val bytes = answer.toByteArray()
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
            ex.close()
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val now = Instant.parse("2026-12-07T10:00:00Z")
    private val course = Uuid.random()
    private val unit = Uuid.random()

    @AfterTest fun stop() = server.stop(0)

    private val topic = """{"title":"Since or for?","explanation":{"format":"blocks","blocks":[{"type":"text","text":"Use **since**."}]},"exercises":[
        {"type":"gaps","instruction":"Complete.","items":[{"text":"She has worked here {{since}} 2019."}]}]}"""

    private fun gateway(token: String? = "tok") = AiGateway(HttpAiApi(base), { token }, { now })

    @Test fun thePresetsAreReadWithTheToken() {
        answer = """[{"id":"grammar","title":"Grammar","description":"English grammar"}]"""
        assertEquals(listOf(AiPreset("grammar", "Grammar", "English grammar")), gateway().presets())
        assertEquals("GET /api/v1/ai/presets ", requests.single())
        assertEquals("Bearer tok", tokens.single())
    }

    @Test fun aDraftIsAskedForWithItsTextsAndReadAsATopic() {
        answer = """{"topic":$topic,"warnings":["only 3 exercises"],"usage":{"remainingToday":7}}"""
        val draft = gateway().draft(course, unit, "grammar", "  She has worked here since 2019.  ", " I mix them up ")
        assertEquals("Since or for?", draft.topic.title)
        assertEquals(1, draft.topic.exercises.size)
        assertEquals(listOf("only 3 exercises"), draft.warnings)
        assertEquals(7, draft.remainingToday)
        val sent = requests.single()
        assertTrue(sent.startsWith("POST /api/v1/ai/topic-drafts "), sent)
        assertTrue(""""text":"She has worked here since 2019."""" in sent && """"context":"I mix them up"""" in sent && """"presetId":"grammar"""" in sent && """"unitId":"$unit"""" in sent, sent)
        assertTrue("previous" !in sent)
    }

    @Test fun changingADraftSendsTheOldOneAndTheNoteAndEveryAskIsANewRequest() {
        answer = """{"topic":$topic,"warnings":[],"usage":{"remainingToday":6}}"""
        val g = gateway()
        val first = g.draft(course, null, "grammar", "She has worked here since 2019.", null)
        g.draft(course, null, "grammar", "She has worked here since 2019.", null, previous = first, previousNote = "make it easier")
        val sent = requests[1]
        assertTrue(""""previous":{"topic":{"title":"Since or for?"""" in sent && """"note":"make it easier"""" in sent, sent)
        val keys = requests.map { Regex(""""requestId":"([^"]+)"""").find(it)!!.groupValues[1] }
        assertEquals(2, keys.toSet().size)
    }

    @Test fun theLimitsAreCheckedBeforeAnythingIsSent() {
        val g = gateway()
        assertEquals(AiProblem.TOO_SHORT, assertFailsWith<AiException> { g.draft(course, unit, "grammar", " ab ", null) }.problem)
        assertEquals(AiProblem.TOO_LONG, assertFailsWith<AiException> { g.draft(course, unit, "grammar", "a".repeat(501), null) }.problem)
        assertEquals(AiProblem.TOO_LONG, assertFailsWith<AiException> { g.draft(course, unit, "grammar", "abc", "c".repeat(501)) }.problem)
        assertEquals(AiProblem.TOO_LONG, assertFailsWith<AiException> { g.draft(course, unit, "grammar", "abc", null, previousNote = "n".repeat(301)) }.problem)
        assertEquals(emptyList(), requests)
        assertEquals(AiProblem.SIGNED_OUT, assertFailsWith<AiException> { gateway(token = null).draft(course, unit, "grammar", "abcd", null) }.problem)
    }

    @Test fun theFailuresOfTheServerBecomeWhatThePersonIsTold() {
        fun problem(code: Int, title: String, detail: String = ""): AiProblem {
            status = code; answer = """{"title":"$title","status":$code,"detail":"$detail"}"""
            return assertFailsWith<AiException> { gateway().draft(course, unit, "grammar", "abcd", null) }.problem
        }
        assertEquals(AiProblem.SIGNED_OUT, problem(401, "unauthorized"))
        assertEquals(AiProblem.NOT_YOURS, problem(403, "forbidden"), "for a course, a 403 means it is someone else's")
        assertEquals(AiProblem.NOT_PUBLISHER, problem(403, "forbidden", "This account may not publish courses"), "not being a publisher is told apart")
        assertEquals(AiProblem.NO_ARCHIVE, problem(422, "no-archive", "This version of the course has no archive to add to"))
        assertEquals(AiProblem.COURSE_CHANGED, problem(409, "version-conflict"))
        assertEquals(AiProblem.NOT_FOUND, problem(404, "not-found"))
        assertEquals(AiProblem.TOO_LONG, problem(413, "context-too-long"))
        assertEquals(AiProblem.INVALID_DRAFT, problem(422, "draft-invalid"))
        assertEquals(AiProblem.QUOTA, problem(429, "quota-exceeded"))
        assertEquals(AiProblem.UNAVAILABLE, problem(502, "ai-unavailable"))
        assertEquals(AiProblem.TIMEOUT, problem(504, "ai-timeout"))
        assertEquals(AiProblem.OTHER, problem(500, "internal-error"))
    }

    @Test fun aTopicTheAppCannotReadIsNotShown() {
        answer = """{"topic":{"title":"T","exercises":[{"type":"gaps","items":[{"text":"no blank"}]}]},"warnings":[],"usage":{"remainingToday":1}}"""
        assertEquals(AiProblem.INVALID_DRAFT, assertFailsWith<AiException> { gateway().draft(course, unit, "grammar", "abcd", null) }.problem)
    }

    @Test fun anUnreachableServerIsSaidSo() {
        val dead = HttpAiApi("http://127.0.0.1:1")
        val problem = assertFailsWith<AiException> { AiGateway(dead, { "tok" }, { now }).draft(course, unit, "grammar", "abcd", null) }.problem
        assertEquals(AiProblem.UNREACHABLE, problem)
    }

    @Test fun noRightToTheAiIsToldAtThePresetsAndAnAddedTopicGoesWithTheTitleTheHashAndTheUnit() {
        status = 403; answer = """{"title":"forbidden","status":403}"""
        assertEquals(AiProblem.NOT_ALLOWED, assertFailsWith<AiException> { gateway().presets() }.problem)
        status = 200; answer = """{"topic":$topic,"warnings":[],"usage":{"remainingToday":6}}"""
        val draft = gateway().draft(course, unit, "grammar", "She has worked here since 2019.", null)
        val topicId = Uuid.random()
        requests.clear()
        status = 201; answer = """{"courseId":"$course","version":4,"hash":"h4","topicId":"$topicId"}"""
        val added = gateway().addTopic(course, unit, "h3", draft, title = " My title ")
        assertEquals(TopicAdded(4, "h4", topicId), added)
        val sent = requests.single()
        assertTrue(sent.startsWith("POST /api/v1/publish/$course/topics "), sent)
        assertTrue(""""baseHash":"h3"""" in sent && """"unitId":"$unit"""" in sent && """"title":"My title"""" in sent, sent)
    }
}
