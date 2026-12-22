package com.polylingy.client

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
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The sync API over HTTP as the [SyncServer] of one signed-in learner ([token] is the session's). The engine is blocking, so every call
 * waits for its answer here; the library behind it (Ktor) is a detail that can be replaced. A failed connection passes through as the
 * exception of the library.
 */
class HttpSyncServer(private val baseUrl: String, private val token: String) : SyncServer, AutoCloseable {
    private val http = HttpClient(CIO) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 120_000
        }
    }

    override fun close() = http.close()

    override fun open(protocol: Int, clientNow: Instant): SyncSession = HttpSession(protocol, clientNow).also { it.call("GET", "/sync/hello") }

    private inner class HttpSession(private val protocol: Int, private val clientNow: Instant) : SyncSession {
        /** Sends a request with the protocol and clock headers; an error answer becomes the exception the engine expects. */
        fun call(method: String, path: String, body: JsonElement? = null, authorized: Boolean = true): JsonElement? {
            val (status, text) = send(method, path, body, authorized) { it.bodyAsText() }
            if (status == 404 && path.startsWith("/catalog/")) return null
            if (status >= 400) throw error(status, text)
            return text.takeIf { it.isNotBlank() }?.let(Json::parseToJsonElement)
        }

        // `prepareRequest(…).execute` hands the answer over as it arrives, so a big file can be written to disk by [read];
        // a plain `request` would first keep the whole body in memory (a course of 60 MB was too much for a phone).
        private fun <T> send(method: String, path: String, body: JsonElement?, authorized: Boolean, read: suspend (HttpResponse) -> T): Pair<Int, T> = runBlocking {
            http.prepareRequest("$baseUrl/api/v1$path") {
                this.method = HttpMethod.parse(method)
                header("X-Polylingy-Protocol", protocol.toString())
                header("X-Client-Time", clientNow.toString())
                if (authorized) header("Authorization", "Bearer $token")
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body.toString())
                }
            }.execute { response -> response.status.value to read(response) }
        }

        private fun error(status: Int, text: String): Exception {
            val problem = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return SyncHttpException(status, "HTTP $status: $text")
            return when (problem["title"]?.jsonPrimitive?.content) {
                "clock-skew" -> ClockSkewException(Instant.parse(problem.getValue("serverNow").jsonPrimitive.content), problem.getValue("skewSeconds").jsonPrimitive.long.seconds)
                "protocol-unsupported" -> UnsupportedProtocolException(problem.getValue("supported").jsonArray.map { it.jsonPrimitive.int })
                else -> SyncHttpException(status, "HTTP $status: $text")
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

        override fun courseFiles(id: Uuid): Map<String, ByteArray> {
            val (status, file) = send("GET", "/catalog/courses/$id/download", null, authorized = false) { if (it.status.value < 400) CourseFilesOnDisk.download(it) else null }
            if (status == 404) return emptyMap()
            if (status >= 400) throw SyncHttpException(status, "HTTP $status while downloading course $id")
            return try {
                CourseFilesOnDisk.open(file!!)
            } catch (e: java.io.IOException) {
                throw SyncHttpException(status, "The course $id from the server is not a readable zip: ${e.message}")
            }
        }
    }
}
