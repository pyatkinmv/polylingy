package com.polylingy.client

import com.polylingy.core.content.CourseJson
import com.polylingy.core.content.Topic
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A way the server can make a topic (docs/server-and-sync.md, D41); [id] is what is sent back with a request. */
data class AiPreset(val id: String, val title: String, val description: String)

/** What the person asks for: a topic about [selection] for [courseId] (and [unitId]) made by the preset [presetId]; [previousTopic] and [previousNote] when changing a draft. */
data class TopicDraftQuery(
    val requestId: Uuid, val courseId: Uuid, val unitId: Uuid?, val presetId: String, val selection: String, val context: String?,
    val previousTopic: String? = null, val previousNote: String? = null,
)

/** The server's answer: the topic as JSON (the course file's form, no ids), what is doubtful about it, and how many requests are left today. */
data class TopicDraftReply(val topicJson: String, val warnings: List<String>, val remainingToday: Int)

/** What went wrong, for the person (the words are in [AiProblem.message]). */
enum class AiProblem(val message: String) {
    OFFLINE("You're offline. Connect to the internet to make a topic."),
    UNREACHABLE("Can't reach the server. Check your connection and try again."),
    SIGNED_OUT("You were signed out. Sign in again to make a topic."),
    NOT_ALLOWED("This account can't use AI yet."),
    NOT_FOUND("That course, unit or preset wasn't found."),
    NOT_YOURS("Topics can only be made for and added to a course you published yourself. Pick another course."),
    NOT_PUBLISHER("This account may not publish courses, so it can't add topics to one."),
    NO_ARCHIVE("The server holds no saved files of this course to add to. Publish the course again first."),
    COURSE_CHANGED("This course has changed on the server since you got it. Update it from the Library, then try again."),
    NOT_SAVED("The topic wasn't added. Try again."),
    TOO_SHORT("Select a little more text: at least ${AiLimits.MIN_SELECTION} characters."),
    TOO_LONG("That text is too long. Keep it shorter."),
    QUOTA("You've used today's limit of requests. Try again tomorrow."),
    UNAVAILABLE("The AI isn't available right now. Try again in a minute."),
    TIMEOUT("The AI took too long to answer. Try again."),
    INVALID_DRAFT("The AI didn't produce a usable topic this time. Try again."),
    OTHER("Something went wrong. Try again."),
}

class AiException(val problem: AiProblem, val detail: String? = null) : RuntimeException(problem.message + (detail?.let { " ($it)" } ?: ""))

/** The limits the server enforces too; the client keeps to them so that a request that would be refused is not sent. */
object AiLimits {
    const val MIN_SELECTION = 3
    const val MAX_SELECTION = 500
    const val MAX_CONTEXT = 500
    const val MAX_NOTE = 300
}

/** A topic added to a course: the course's new [version] and its [hash] (as the catalog shows them), and the new topic's [topicId]. */
data class TopicAdded(val version: Int, val hash: String, val topicId: Uuid)

/** The server's AI over its fixed operations; implemented over HTTP on desktops. */
interface AiApi {
    /** The presets a topic can be made by. [AiProblem.NOT_ALLOWED] when the account may not use the AI. */
    fun presets(token: String): List<AiPreset>

    /** Asks for a draft (a minute at most). Nothing is saved anywhere. */
    fun topicDraft(token: String, query: TopicDraftQuery): TopicDraftReply

    /**
     * Adds the topic to the end of [unitId] of the person's own course (of the course when it has no units) as its next version.
     * [baseHash] is the hash of the version they hold; a course that has changed since is [AiProblem.COURSE_CHANGED].
     */
    fun addTopic(token: String, courseId: Uuid, unitId: Uuid?, baseHash: String, topicJson: String): TopicAdded
}

/** The app run without a server. */
object NoAiApi : AiApi {
    override fun presets(token: String): List<AiPreset> = throw AiException(AiProblem.OFFLINE)
    override fun topicDraft(token: String, query: TopicDraftQuery): TopicDraftReply = throw AiException(AiProblem.OFFLINE)
    override fun addTopic(token: String, courseId: Uuid, unitId: Uuid?, baseHash: String, topicJson: String): TopicAdded = throw AiException(AiProblem.OFFLINE)
}

/** A draft ready to look at: the [topic] as the app reads it, its JSON ([topicJson], to send back when changing it), and what the server said. */
data class TopicDraft(val topic: Topic, val topicJson: String, val warnings: List<String>, val remainingToday: Int)

/**
 * The AI for the screens: the signed-in person's token goes with every call, the limits are checked before anything is sent,
 * and the answer is read once more here as a topic of a course file. Calls block; the app runs them off the screen's thread.
 */
class AiGateway(
    private val api: AiApi,
    private val token: () -> String?,
    private val now: () -> Instant,
    private val newRequestId: () -> Uuid = Uuid::random,
) {
    private fun token() = token.invoke() ?: throw AiException(AiProblem.SIGNED_OUT)

    fun presets(): List<AiPreset> = api.presets(token())

    /** Asks for a draft; a new request key is made for each call, so asking again is a new request (and counts again). */
    fun draft(courseId: Uuid, unitId: Uuid?, presetId: String, selection: String, context: String?, previous: TopicDraft? = null, previousNote: String? = null): TopicDraft {
        val text = selection.trim()
        val length = text.codePointCountSafe()
        if (length < AiLimits.MIN_SELECTION) throw AiException(AiProblem.TOO_SHORT)
        if (length > AiLimits.MAX_SELECTION) throw AiException(AiProblem.TOO_LONG, "at most ${AiLimits.MAX_SELECTION} characters")
        val note = context?.trim()?.takeIf { it.isNotEmpty() }
        if (note != null && note.codePointCountSafe() > AiLimits.MAX_CONTEXT) throw AiException(AiProblem.TOO_LONG, "the note: at most ${AiLimits.MAX_CONTEXT} characters")
        val change = previousNote?.trim()?.takeIf { it.isNotEmpty() }
        if (change != null && change.codePointCountSafe() > AiLimits.MAX_NOTE) throw AiException(AiProblem.TOO_LONG, "the change request: at most ${AiLimits.MAX_NOTE} characters")
        val reply = api.topicDraft(token(), TopicDraftQuery(newRequestId(), courseId, unitId, presetId, text, note, previous?.topicJson, change))
        return TopicDraft(read(reply.topicJson), reply.topicJson, reply.warnings, reply.remainingToday)
    }

    /** Adds the draft (with [title] when the person changed it) to the course on the server: [baseHash] is the hash of the version this device holds. */
    fun addTopic(courseId: Uuid, unitId: Uuid?, baseHash: String, draft: TopicDraft, title: String? = null): TopicAdded {
        val topic = Json.parseToJsonElement(draft.topicJson) as? JsonObject ?: throw AiException(AiProblem.INVALID_DRAFT)
        val named = title?.trim()?.takeIf { it.isNotEmpty() }?.let { JsonObject(topic + ("title" to JsonPrimitive(it))) } ?: topic
        return api.addTopic(token(), courseId, unitId, baseHash, named.toString())
    }

    /** The topic as the app reads it; what the server accepted is read again here, so a topic this app can't read is never shown. */
    private fun read(topicJson: String): Topic {
        val topic = Json.parseToJsonElement(topicJson) as? JsonObject ?: throw AiException(AiProblem.INVALID_DRAFT)
        val wrapped = buildJsonObject {
            put("name", "Draft")
            put("units", buildJsonArray { add(buildJsonObject { put("title", "Draft"); put("topics", buildJsonArray { add(topic) }) }) })
        }
        return try {
            CourseJson.read(wrapped.toString(), now()).course.units.single().topics.single()
        } catch (e: com.polylingy.core.content.CourseFormatException) {
            throw AiException(AiProblem.INVALID_DRAFT, e.problems.firstOrNull()?.toString())
        }
    }

    private fun String.codePointCountSafe(): Int {
        var n = 0; var i = 0
        while (i < length) { i += if (this[i].isHighSurrogate() && i + 1 < length) 2 else 1; n++ }
        return n
    }
}

internal fun JsonArray.strings(): List<String> = mapNotNull { (it as? JsonPrimitive)?.content }
