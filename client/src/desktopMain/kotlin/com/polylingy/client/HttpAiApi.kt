package com.polylingy.client

import kotlin.uuid.Uuid
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The AI of the server over HTTP (D41). A draft may take a minute or two (the server asks the model, and asks once more if it must), so the wait is long. */
class HttpAiApi(private val baseUrl: String) : AiApi, AutoCloseable {
    private val http = HttpClient(CIO) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 150_000
        }
    }

    override fun close() = http.close()

    private fun call(method: String, path: String, token: String, body: JsonElement? = null, ofCourse: Boolean = false): JsonElement {
        val (status, text) = try {
            runBlocking {
                val response = http.request("$baseUrl/api/v1$path") {
                    this.method = HttpMethod.parse(method)
                    header("Authorization", "Bearer $token")
                    if (body != null) {
                        contentType(ContentType.Application.Json)
                        setBody(body.toString())
                    }
                }
                response.status.value to response.bodyAsText()
            }
        } catch (e: Exception) {
            throw AiException(AiProblem.UNREACHABLE, e.message ?: e::class.simpleName)
        }
        if (status >= 400) throw problem(status, text, ofCourse)
        return Json.parseToJsonElement(text)
    }

    /** What the server said went wrong (`application/problem+json`: `title` is the kind), as the person is told. */
    private fun problem(status: Int, text: String, ofCourse: Boolean = false): AiException {
        val body = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
        val kind = body?.get("title")?.jsonPrimitive?.content
        val detail = body?.get("detail")?.jsonPrimitive?.content.orEmpty()
        val problem = when {
            status == 401 -> AiProblem.SIGNED_OUT
            // Saving into a course is refused for two reasons, told apart by what the server says: not a publisher, or not the author of this course.
            status == 403 -> if (!ofCourse) AiProblem.NOT_ALLOWED else if ("may not publish" in detail) AiProblem.NOT_PUBLISHER else AiProblem.NOT_YOURS
            kind == "version-conflict" -> AiProblem.COURSE_CHANGED
            status == 404 -> AiProblem.NOT_FOUND
            kind == "selection-too-short" -> AiProblem.TOO_SHORT
            status == 413 -> AiProblem.TOO_LONG
            kind == "no-archive" -> AiProblem.NO_ARCHIVE
            status == 422 -> AiProblem.INVALID_DRAFT
            status == 429 -> AiProblem.QUOTA
            status == 502 -> AiProblem.UNAVAILABLE
            status == 503 -> AiProblem.UNAVAILABLE
            status == 504 -> AiProblem.TIMEOUT
            else -> AiProblem.OTHER
        }
        return AiException(problem, "HTTP $status${kind?.let { " $it" } ?: ""}")
    }

    override fun presets(token: String): List<AiPreset> = call("GET", "/ai/presets", token).jsonArray.map {
        val e = it.jsonObject
        AiPreset(e.getValue("id").jsonPrimitive.content, e.getValue("title").jsonPrimitive.content, e["description"]?.jsonPrimitive?.content.orEmpty())
    }

    override fun topicDraft(token: String, query: TopicDraftQuery): TopicDraftReply {
        val body = buildJsonObject {
            put("requestId", query.requestId.toString())
            put("courseId", query.courseId.toString())
            query.unitId?.let { put("unitId", it.toString()) }
            put("presetId", query.presetId)
            put("selection", buildJsonObject { put("text", query.selection) })
            query.context?.let { put("context", it) }
            query.previousTopic?.let { topic ->
                put("previous", buildJsonObject {
                    put("topic", Json.parseToJsonElement(topic))
                    query.previousNote?.let { put("note", it) }
                })
            }
        }
        val answer = call("POST", "/ai/topic-drafts", token, body, ofCourse = true).jsonObject
        return TopicDraftReply(
            answer.getValue("topic").toString(),
            (answer["warnings"] as? JsonArray)?.strings().orEmpty(),
            (answer["usage"] as? JsonObject)?.get("remainingToday")?.jsonPrimitive?.int ?: 0,
        )
    }

    override fun addTopic(token: String, courseId: Uuid, unitId: Uuid?, baseHash: String, topicJson: String): TopicAdded {
        val body = buildJsonObject {
            unitId?.let { put("unitId", it.toString()) }
            put("baseHash", baseHash)
            put("topic", Json.parseToJsonElement(topicJson))
        }
        val answer = call("POST", "/publish/$courseId/topics", token, body, ofCourse = true).jsonObject
        return TopicAdded(answer.getValue("version").jsonPrimitive.int, answer.getValue("hash").jsonPrimitive.content, Uuid.parse(answer.getValue("topicId").jsonPrimitive.content))
    }
}
