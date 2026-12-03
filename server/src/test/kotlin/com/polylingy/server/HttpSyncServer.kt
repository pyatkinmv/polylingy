package com.polylingy.server

import com.polylingy.content.ContentJson
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.RulesSpec
import com.polylingy.core.sync.ClockSkewException
import com.polylingy.core.sync.EventPage
import com.polylingy.core.sync.MyCourseEntry
import com.polylingy.core.sync.PublishedCourse
import com.polylingy.core.sync.PushResult
import com.polylingy.core.sync.RawEvent
import com.polylingy.core.sync.ServerEvent
import com.polylingy.core.sync.SettingsEntry
import com.polylingy.core.sync.SyncServer
import com.polylingy.core.sync.SyncSession
import com.polylingy.core.sync.UnsupportedProtocolException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The sync API over HTTP, as a [SyncServer] of one signed-in learner: what the desktop client will do in the same way (it gets its own
 * adapter in the app). It lets the contract tests of core run against the real server.
 */
class HttpSyncServer(private val baseUrl: String, private val token: String) : SyncServer {
    private val http = HttpClient.newHttpClient()

    override fun open(protocol: Int, clientNow: Instant): SyncSession = HttpSession(protocol, clientNow).also { it.call("GET", "/sync/hello") }

    private inner class HttpSession(private val protocol: Int, private val clientNow: Instant) : SyncSession {
        /** Sends a request with the protocol and clock headers; an error answer becomes the exception the contract expects. */
        fun call(method: String, path: String, body: JsonElement? = null, authorized: Boolean = true): JsonElement? {
            val builder = HttpRequest.newBuilder(URI("$baseUrl/api/v1$path"))
                .method(method, body?.let { HttpRequest.BodyPublishers.ofString(it.toString()) } ?: HttpRequest.BodyPublishers.noBody())
                .header("X-Polylingy-Protocol", protocol.toString()).header("X-Client-Time", clientNow.toString())
            if (body != null) builder.header("Content-Type", "application/json")
            if (authorized) builder.header("Authorization", "Bearer $token")
            val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() == 404 && path.startsWith("/catalog/")) return null
            if (response.statusCode() >= 400) throw error(response)
            return response.body().takeIf { it.isNotBlank() }?.let(Json::parseToJsonElement)
        }

        private fun error(response: HttpResponse<String>): Exception {
            val problem = runCatching { Json.parseToJsonElement(response.body()).jsonObject }.getOrNull()
                ?: return IllegalStateException("HTTP ${response.statusCode()}: ${response.body()}")
            return when (problem["title"]?.jsonPrimitive?.content) {
                "clock-skew" -> ClockSkewException(Instant.parse(problem.getValue("serverNow").jsonPrimitive.content), problem.getValue("skewSeconds").jsonPrimitive.long.seconds)
                "protocol-unsupported" -> UnsupportedProtocolException(problem.getValue("supported").jsonArray.map { it.jsonPrimitive.int })
                else -> IllegalStateException("HTTP ${response.statusCode()}: ${response.body()}")
            }
        }

        override fun push(events: List<RawEvent>): PushResult {
            val answer = call("POST", "/sync/events", buildJsonObject { putJsonArray("events") { events.forEach { add(JsonPrimitive(it.json)) } } })!!.jsonObject
            return PushResult(answer.getValue("accepted").jsonPrimitive.int, answer.getValue("duplicates").jsonPrimitive.int)
        }

        override fun pull(after: Long, limit: Int): EventPage {
            val answer = call("GET", "/sync/events?after=$after&limit=$limit")!!.jsonObject
            val events = answer.getValue("events").jsonArray.map {
                val e = it.jsonObject
                ServerEvent(e.getValue("seq").jsonPrimitive.long, Instant.parse(e.getValue("receivedAt").jsonPrimitive.content), RawEvent.parse(e.getValue("json").jsonPrimitive.content))
            }
            return EventPage(events, answer.getValue("lastSeq").jsonPrimitive.long, answer.getValue("more").jsonPrimitive.boolean)
        }

        private fun settingsOf(e: JsonObject) = SettingsEntry(
            Uuid.parse(e.getValue("courseId").jsonPrimitive.content),
            ContentJson.decode(RulesSpec.serializer(), e.getValue("body").jsonPrimitive.content),
            Instant.parse(e.getValue("updatedAt").jsonPrimitive.content),
        )

        override fun settings(): List<SettingsEntry> = call("GET", "/sync/settings")!!.jsonArray.map { settingsOf(it.jsonObject) }

        override fun putSettings(entry: SettingsEntry): SettingsEntry = settingsOf(
            call("PUT", "/sync/settings/${entry.courseId}", buildJsonObject {
                put("updatedAt", entry.updatedAt.toString())
                put("body", ContentJson.strict.encodeToString(RulesSpec.serializer(), entry.rules))
            })!!.jsonObject,
        )

        private fun myCourseOf(e: JsonObject) = MyCourseEntry(
            Uuid.parse(e.getValue("courseId").jsonPrimitive.content), e.getValue("present").jsonPrimitive.boolean, Instant.parse(e.getValue("changedAt").jsonPrimitive.content),
        )

        override fun myCourses(): List<MyCourseEntry> = call("GET", "/sync/my-courses")!!.jsonArray.map { myCourseOf(it.jsonObject) }

        override fun putMyCourse(entry: MyCourseEntry): MyCourseEntry = myCourseOf(
            call("PUT", "/sync/my-courses/${entry.courseId}", buildJsonObject {
                put("present", entry.present)
                put("changedAt", entry.changedAt.toString())
            })!!.jsonObject,
        )

        override fun course(id: Uuid): PublishedCourse? {
            val e = call("GET", "/catalog/courses/$id", authorized = false)?.jsonObject ?: return null
            return PublishedCourse(
                id, e.getValue("version").jsonPrimitive.int, e.getValue("hash").jsonPrimitive.content,
                AppVersion.parse(e.getValue("minAppVersion").jsonPrimitive.content), e.getValue("json").jsonPrimitive.content,
            )
        }
    }
}
