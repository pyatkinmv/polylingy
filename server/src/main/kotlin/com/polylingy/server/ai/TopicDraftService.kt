package com.polylingy.server.ai

import com.polylingy.server.catalog.api.OwnedCourses
import com.polylingy.server.catalog.api.OwnedLookup
import com.polylingy.server.web.ApiException
import com.polylingy.server.web.Audit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.ZoneOffset
import java.util.UUID

/** What a person asks for: a topic about [selection] for [courseId] (and [unitId]), made by the preset [presetId]. [previous] is the draft to change, with the person's [previousNote]. */
class DraftRequest(
    val requestKey: UUID, val courseId: UUID, val unitId: UUID?, val presetId: String, val selection: String, val context: String?,
    val previousTopic: String?, val previousNote: String?,
)

/** A topic draft ([topicJson], the topic of a course file without ids), what is doubtful about it, and how many requests are left today. */
class DraftResult(val topicJson: String, val warnings: List<String>, val remainingToday: Int)

/**
 * The topic drafts (docs/server-and-sync.md, D41). Nothing is saved to a course here. In order: the person may use the AI and the request is
 * well-formed and small, the course is theirs, the request fits the day's limits and is written down, the model is asked, its answer is read
 * strictly, and one failed answer is given back to the model with what is wrong (once). The same request key twice gives the same answer.
 */
@Service
class TopicDraftService(
    private val store: AiStore,
    private val model: TopicModel,
    private val courses: OwnedCourses,
    private val clock: Clock,
    @Value("\${polylingy.ai.daily-limit:20}") private val dailyLimit: Int,
    @Value("\${polylingy.ai.global-daily-limit:200}") private val globalDailyLimit: Int,
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun presets() = store.presets()

    fun draft(userId: UUID, request: DraftRequest): DraftResult {
        if (!store.mayUseAi(userId)) throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "This account may not use the AI")
        val selection = request.selection.trim()
        val context = request.context?.trim()?.takeIf { it.isNotEmpty() }
        val note = request.previousNote?.trim()?.takeIf { it.isNotEmpty() }
        checkSizes(selection, context, note, request.previousTopic)
        val course = when (val found = courses.latest(userId, request.courseId)) {
            is OwnedLookup.Mine -> found.course
            OwnedLookup.NotMine -> throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "A topic can only be made for a course you published yourself")
            OwnedLookup.Missing -> throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such course")
        }
        val unitTitle = request.unitId?.let { unitTitle(course.json, it) ?: throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such unit in the course") }
        val preset = store.preset(request.presetId) ?: throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such preset")

        val message = message(course.name, unitTitle, selection, context, request.previousTopic, note)
        val now = clock.instant()
        val dayStart = now.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant()
        val reserved = when (val r = store.reserve(userId, request.requestKey, now, dayStart, preset, request.courseId, message, dailyLimit, globalDailyLimit)) {
            is Reservation.Replay -> return replay(r.answer, dailyLimit - store.usedToday(userId, dayStart))
            Reservation.KeyUsed -> throw ApiException(HttpStatus.CONFLICT, "request-key-used", "This request key belongs to an earlier request; use a new one")
            is Reservation.Exceeded -> throw ApiException(
                HttpStatus.TOO_MANY_REQUESTS, "quota-exceeded",
                if (r.global) "The AI has reached its limit for today; try again tomorrow" else "You have used your $dailyLimit requests for today",
                mapOf("remainingToday" to 0),
            )
            is Reservation.Reserved -> r
        }
        Audit.record("ai-topic-draft", userId, "course" to request.courseId, "preset" to preset.slug)
        return ask(userId, reserved, preset, message, dayStart)
    }

    private fun ask(userId: UUID, reserved: Reservation.Reserved, preset: Preset, message: String, dayStart: java.time.Instant): DraftResult {
        val started = clock.millis()
        var attempts = 0
        var tokens = Triple<Int?, Int?, Int?>(null, null, null)
        fun add(r: ModelReply) { tokens = Triple(sum(tokens.first, r.inputTokens), sum(tokens.second, r.outputTokens), sum(tokens.third, r.thinkingTokens)) }
        fun end(status: String, answer: String?) = store.finish(reserved.id, status, attempts, tokens, clock.millis() - started, answer)
        val turns = mutableListOf(ModelTurn(false, message))
        try {
            var last = ""
            var problems = emptyList<String>()
            while (attempts < 2) {
                attempts++
                val reply = model.generate(ModelRequest(preset.model, preset.prompt, turns, preset.thinkingBudget, TopicSchema.JSON))
                add(reply)
                last = reply.text
                val checked = TopicDraftChecker.check(reply.text, kotlin.time.Instant.fromEpochMilliseconds(clock.millis()))
                if (checked.topic != null) {
                    val wire = wire(checked.topic, checked.warnings)
                    end("ok", wire)
                    return replay(wire, dailyLimit - store.usedToday(userId, dayStart))
                }
                problems = checked.problems
                turns += ModelTurn(true, reply.text)
                turns += ModelTurn(false, "The topic was not accepted. Problems:\n" + problems.joinToString("\n") { "- $it" } + "\nReturn the whole corrected topic as JSON, in the same format.")
            }
            end("invalid", last)
            throw ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "draft-invalid", "The AI did not produce a valid topic; try again", mapOf("problems" to problems.take(10)))
        } catch (e: ModelTimeout) {
            end("timeout", null)
            throw ApiException(HttpStatus.GATEWAY_TIMEOUT, "ai-timeout", "The AI did not answer in time; try again")
        } catch (e: ModelUnavailable) {
            end("unavailable", null)
            throw ApiException(HttpStatus.BAD_GATEWAY, "ai-unavailable", "The AI is not available now; try again later")
        }
    }

    private fun sum(a: Int?, b: Int?) = if (a == null && b == null) null else (a ?: 0) + (b ?: 0)

    private fun wire(topic: JsonObject, warnings: List<String>) = buildJsonObject {
        put("topic", topic)
        putJsonArray("warnings") { warnings.forEach { add(JsonPrimitive(it)) } }
    }.toString()

    private fun replay(stored: String, remaining: Int): DraftResult {
        val root = json.parseToJsonElement(stored) as JsonObject
        val warnings = (root["warnings"] as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }
        return DraftResult(root["topic"].toString(), warnings, remaining.coerceAtLeast(0))
    }

    private fun checkSizes(selection: String, context: String?, note: String?, previous: String?) {
        val length = selection.codePointCount(0, selection.length)
        if (length < MIN_SELECTION) throw ApiException(HttpStatus.BAD_REQUEST, "selection-too-short", "Select at least $MIN_SELECTION characters")
        fun tooLong(name: String, max: Int) = ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "$name-too-long", "The $name is longer than $max characters")
        if (length > MAX_SELECTION) throw tooLong("selection", MAX_SELECTION)
        if (context != null && context.codePointCount(0, context.length) > MAX_CONTEXT) throw tooLong("context", MAX_CONTEXT)
        if (note != null && note.codePointCount(0, note.length) > MAX_NOTE) throw tooLong("note", MAX_NOTE)
        if (previous != null) {
            if (previous.length > MAX_PREVIOUS) throw tooLong("previous draft", MAX_PREVIOUS)
            if (runCatching { json.parseToJsonElement(previous) }.getOrNull() !is JsonObject) throw ApiException(HttpStatus.BAD_REQUEST, "invalid-previous", "The previous draft is not a topic")
        }
    }

    private fun unitTitle(courseJson: String, unitId: UUID): String? =
        ((json.parseToJsonElement(courseJson) as? JsonObject)?.get("units") as? JsonArray)?.map { it as JsonObject }
            ?.firstOrNull { (it["id"] as? JsonPrimitive)?.content.equals(unitId.toString(), ignoreCase = true) }
            ?.let { (it["title"] as? JsonPrimitive)?.content }

    private fun message(course: String, unit: String?, selection: String, context: String?, previous: String?, note: String?) = buildString {
        appendLine("Course: $course")
        if (unit != null) appendLine("Unit: $unit")
        appendLine()
        appendLine("Selected text:")
        appendLine("\"$selection\"")
        if (context != null) { appendLine(); appendLine("The learner's note: $context") }
        if (previous != null) {
            appendLine(); appendLine("Previous draft of the topic (JSON):"); appendLine(previous); appendLine()
            appendLine(if (note != null) "Make a new draft that changes it as the learner asks: $note" else "Make a different draft of the topic for the same selected text.")
        }
        append("Build the topic.")
    }

    companion object {
        const val MIN_SELECTION = 3
        const val MAX_SELECTION = 500
        const val MAX_CONTEXT = 500
        const val MAX_NOTE = 300
        const val MAX_PREVIOUS = 64_000
    }

    private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())
}
