package com.polylingy.core.sync

import com.polylingy.core.PolylingyJson
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.RulesSpec
import com.polylingy.core.journal.EventEnvelope
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The agreement between a client and the sync server, version 1 (docs/server-and-sync.md, P2, D9, D13–D16, D19).
 *
 * The server is "dumb" about the journal: of an event it reads only the envelope ([RawEvent]) and keeps the rest as it came, so an
 * event of a type or schema this app doesn't know passes through it, and through a client, unchanged.
 */
const val SYNC_PROTOCOL_VERSION = 1

/** How far a device's clock may differ from the server's before the server refuses to sync it (D13). */
val MAX_CLOCK_SKEW: Duration = 5.minutes

/**
 * An event as it travels: the envelope's own fields and the whole envelope as JSON text. [eventType] is the `type` of the event
 * inside it and [courseId] the course it is about, if it has one; both are read from [json] and may be unknown to this app.
 */
data class RawEvent(
    val eventId: Uuid,
    val deviceId: Uuid,
    val occurredAt: String,
    val schemaVersion: Int,
    val eventType: String,
    val courseId: Uuid?,
    val json: String,
) {
    /** The typed event, or null when this app doesn't know it (a newer type or schema): such an event is kept, not replayed. */
    fun toEnvelopeOrNull(): EventEnvelope? = try {
        PolylingyJson.decodeFromString(EventEnvelope.serializer(), json)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    companion object {
        fun of(envelope: EventEnvelope): RawEvent = parse(PolylingyJson.encodeToString(EventEnvelope.serializer(), envelope))

        /** Reads the envelope fields of [json]; throws [IllegalArgumentException] when even those are missing. */
        fun parse(json: String): RawEvent {
            val root = try {
                PolylingyJson.parseToJsonElement(json).jsonObject
            } catch (e: SerializationException) {
                throw IllegalArgumentException("An event is a JSON object: ${e.message}")
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("An event is a JSON object: ${e.message}")
            }
            fun text(o: JsonObject, key: String) = (o[key] as? JsonPrimitive)?.contentOrNull ?: throw IllegalArgumentException("An event needs \"$key\"")
            val event = root["event"] as? JsonObject ?: throw IllegalArgumentException("An event needs \"event\"")
            return RawEvent(
                eventId = Uuid.parse(text(root, "eventId")),
                deviceId = Uuid.parse(text(root, "deviceId")),
                occurredAt = text(root, "occurredAt"),
                schemaVersion = root["schemaVersion"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: EventEnvelope.CURRENT_SCHEMA_VERSION,
                eventType = text(event, "type"),
                courseId = (event["courseId"] as? JsonPrimitive)?.contentOrNull?.let { runCatching { Uuid.parse(it) }.getOrNull() },
                json = json,
            )
        }
    }
}

/** An event as the server keeps it: [seq] is the server's own number, in the order of arrival; [receivedAt] its clock then. */
data class ServerEvent(val seq: Long, val receivedAt: Instant, val raw: RawEvent)

/** [accepted] events were new, [duplicates] were already there (the same `eventId`): sending twice is safe. */
data class PushResult(val accepted: Int, val duplicates: Int)

/** Events after some [seq], at most one page; [more] says there are more after [lastSeq]. */
data class EventPage(val events: List<ServerEvent>, val lastSeq: Long, val more: Boolean)

/** The settings of a course as the server keeps them: all of them as one set, the last change wins (D16). */
data class SettingsEntry(val courseId: Uuid, val rules: RulesSpec, val updatedAt: Instant)

/**
 * A row of "my courses" (D15): the course is in the learner's list ([present]) or was taken out of it. A removal is kept as a row,
 * so that every device learns of it; the later [changedAt] wins.
 */
data class MyCourseEntry(val courseId: Uuid, val present: Boolean, val changedAt: Instant)

/** A course as the catalog gives it (D14, D17): [version] and [hash] are the server's, [minAppVersion] is the app that can read it. */
data class PublishedCourse(val id: Uuid, val version: Int, val hash: String, val minAppVersion: AppVersion, val json: String)

/** The server refused to talk to a device whose clock is [skew] away from its own ([serverNow]); the user must be told (D13). */
class ClockSkewException(val serverNow: Instant, val skew: Duration) : RuntimeException("The device's clock is $skew off the server's ($serverNow)")

/** The server doesn't speak the protocol version the client asked for; [supported] are the ones it does. */
class UnsupportedProtocolException(val supported: List<Int>) : RuntimeException("Protocol version not supported; the server speaks $supported")

/** The server's side of the agreement, for one signed-in learner. Implemented by the real server (over HTTP) and by [InMemorySyncServer]. */
interface SyncServer {
    /** Starts a talk: checks the protocol version and the device's clock ([clientNow]); throws [UnsupportedProtocolException] or [ClockSkewException]. */
    fun open(protocol: Int, clientNow: Instant): SyncSession
}

interface SyncSession {
    /** Stores the events it doesn't have yet. */
    fun push(events: List<RawEvent>): PushResult

    /** The events that arrived after number [after] (0 — from the start), at most [limit] of them, oldest first. */
    fun pull(after: Long, limit: Int): EventPage

    fun settings(): List<SettingsEntry>

    /** Stores the settings if they are not older than what the server has; returns what the server holds after that. */
    fun putSettings(entry: SettingsEntry): SettingsEntry

    fun myCourses(): List<MyCourseEntry>

    /** Stores the row if it is not older than what the server has; returns what the server holds after that. */
    fun putMyCourse(entry: MyCourseEntry): MyCourseEntry

    /** A published course, or null when the catalog has none with this id (or it was removed). */
    fun course(id: Uuid): PublishedCourse?

    /**
     * The pictures and sounds of a published course, by their `src` in the course (`images/a.png`), for installing it; empty when it
     * has none of its own. A session that can't tell returns the default, an empty map. The map may keep the bytes on disk and read a file when it
     * is asked for; if it is [AutoCloseable] the engine closes it after installing.
     */
    fun courseFiles(id: Uuid): Map<String, ByteArray> = emptyMap()
}
