package com.polylingy.server

import com.polylingy.server.ai.GeminiTopicModel
import com.polylingy.server.ai.ModelRequest
import com.polylingy.server.ai.ModelTimeout
import com.polylingy.server.ai.ModelTurn
import com.polylingy.server.ai.ModelUnavailable
import com.polylingy.server.ai.TopicSchema
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The adapter against a stand-in for the Gemini interface: what it sends (the key as a header, the schema, the thinking limit) and how it reads the answer. */
class GeminiTopicModelTest {
    private var seenPath = ""
    private var seenKey: String? = null
    private var seenBody = ""
    private var status = 200
    private var answer = ""
    private var delayMillis = 0L

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).also {
        it.createContext("/") { exchange ->
            seenPath = exchange.requestURI.path
            seenKey = exchange.requestHeaders.getFirst("x-goog-api-key")
            seenBody = String(exchange.requestBody.readAllBytes())
            Thread.sleep(delayMillis)
            val bytes = answer.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { out -> out.write(bytes) }
        }
        it.start()
    }

    @AfterTest fun stop() = server.stop(0)

    private fun model(key: String = "secret-key", timeout: Long = 5) = GeminiTopicModel(key, "http://127.0.0.1:${server.address.port}/v1beta", timeout)
    private fun request(budget: Int? = 1024) = ModelRequest("gemini-3.5-flash", "the preset", listOf(ModelTurn(false, "make a topic")), budget, TopicSchema.JSON)

    @Test fun itSendsThePresetTheSchemaAndTheLimitAndReadsTheAnswerAndTheTokens() {
        answer = """{"candidates":[{"content":{"parts":[{"text":"{\"title\":\"T\"}"}]}}],"usageMetadata":{"promptTokenCount":900,"candidatesTokenCount":1500,"thoughtsTokenCount":300}}"""
        val reply = model().generate(request())
        assertEquals("""{"title":"T"}""", reply.text)
        assertEquals(Triple(900, 1500, 300), Triple(reply.inputTokens, reply.outputTokens, reply.thinkingTokens))
        assertEquals("/v1beta/models/gemini-3.5-flash:generateContent", seenPath)
        assertEquals("secret-key", seenKey)
        assertTrue(""""thinkingBudget":1024""" in seenBody && "responseJsonSchema" in seenBody && "the preset" in seenBody && "make a topic" in seenBody, seenBody)
        assertTrue("secret-key" !in seenBody)
    }

    @Test fun noLimitMeansNoThinkingConfig() {
        answer = """{"candidates":[{"content":{"parts":[{"text":"{}"}]}}]}"""
        model().generate(request(budget = null))
        assertTrue("thinkingConfig" !in seenBody)
    }

    @Test fun aRefusalOrAnEmptyAnswerIsUnavailable() {
        status = 429; answer = "{}"
        assertFailsWith<ModelUnavailable> { model().generate(request()) }
        status = 200; answer = """{"candidates":[]}"""
        assertFailsWith<ModelUnavailable> { model().generate(request()) }
    }

    @Test fun withoutAKeyNothingIsSent() {
        assertFailsWith<ModelUnavailable> { model(key = "").generate(request()) }
        assertEquals("", seenPath)
    }

    @Test fun aSlowModelTimesOut() {
        delayMillis = 2500; answer = "{}"
        assertFailsWith<ModelTimeout> { model(timeout = 1).generate(request()) }
    }
}
