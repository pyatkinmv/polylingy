package com.polylingy.server.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration

/**
 * Gemini over its REST interface (`generateContent` with a response schema). The key comes from the environment of the server
 * (`POLYLINGY_AI_KEY`) and goes nowhere else: it is not logged and not sent to the client. Nothing of the texts is logged either.
 */
@Component
class GeminiTopicModel(
    @Value("\${polylingy.ai.key:}") private val key: String,
    @Value("\${polylingy.ai.base-url:https://generativelanguage.googleapis.com/v1beta}") private val baseUrl: String,
    @Value("\${polylingy.ai.timeout-seconds:60}") private val timeoutSeconds: Long,
) : TopicModel {
    private val log = LoggerFactory.getLogger(javaClass)
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    private val json = Json { ignoreUnknownKeys = true }

    override fun generate(request: ModelRequest): ModelReply {
        if (key.isBlank()) throw ModelUnavailable("The AI is not set up on this server")
        val response = try {
            http.send(
                HttpRequest.newBuilder(URI("$baseUrl/models/${request.model}:generateContent"))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json").header("x-goog-api-key", key)
                    .POST(HttpRequest.BodyPublishers.ofString(body(request))).build(),
                HttpResponse.BodyHandlers.ofString(),
            )
        } catch (e: HttpTimeoutException) {
            throw ModelTimeout()
        } catch (e: java.io.IOException) {
            throw ModelUnavailable("The model could not be reached: ${e.javaClass.simpleName}")
        }
        if (response.statusCode() != 200) {
            log.warn("The model answered with status {}", response.statusCode())
            throw ModelUnavailable("The model answered with status ${response.statusCode()}")
        }
        return reply(response.body())
    }

    internal fun body(request: ModelRequest): String = buildJsonObject {
        putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", request.system) }) } }
        put("contents", buildJsonArray {
            request.turns.forEach { turn ->
                add(buildJsonObject {
                    put("role", if (turn.fromModel) "model" else "user")
                    putJsonArray("parts") { add(buildJsonObject { put("text", turn.text) }) }
                })
            }
        })
        putJsonObject("generationConfig") {
            put("responseMimeType", "application/json")
            put("responseJsonSchema", json.parseToJsonElement(request.schema))
            put("temperature", 0.7)
            request.thinkingBudget?.let { putJsonObject("thinkingConfig") { put("thinkingBudget", it) } }
        }
    }.toString()

    private fun reply(text: String): ModelReply {
        val root = try { json.parseToJsonElement(text).jsonObject } catch (e: Exception) { throw ModelUnavailable("The model's answer is not JSON") }
        val parts = (root["candidates"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts") as? JsonArray
        val answer = parts?.mapNotNull { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull }?.joinToString("")
        if (answer.isNullOrBlank()) throw ModelUnavailable("The model gave no answer")
        val usage = root["usageMetadata"] as? JsonObject
        fun count(name: String) = (usage?.get(name) as? JsonPrimitive)?.intOrNull
        return ModelReply(answer, count("promptTokenCount"), count("candidatesTokenCount"), count("thoughtsTokenCount"))
    }
}
