package com.polylingy.core.content

import com.polylingy.content.ContentFormatException
import com.polylingy.content.ContentJson
import com.polylingy.content.Path
import com.polylingy.content.Problem
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A course file that can't be imported; [problems] lists everything wrong with it, each with its path. */
class CourseFormatException(val problems: List<Problem>) : IllegalArgumentException(problems.joinToString("\n"))

/**
 * A course read from a file. [warnings] is always empty now: it listed content of a newer format this app skipped, and a course
 * is read strictly. It stays until the import of files is removed from the app.
 */
data class ReadCourse(val course: Course, val warnings: List<Problem> = emptyList())

/** The course file: reading with every check of docs/content-format.md, writing, and storage. */
object CourseJson {
    /**
     * Reads a course file, strictly: anything the format does not know is a problem. Missing, non-UUID or repeated ids get fresh UUIDs;
     * `createdAt` defaults to [now]. The file is taken to be written the way this app writes it: it has no format number, and the course
     * is stamped by whoever saves it ([Course.minAppVersion]). A `formatVersion` left in a file from before is ignored.
     */
    fun read(text: String, now: Instant): ReadCourse {
        val root = withoutFormatVersion(parse(text))
        val normalized = ContentJson.strict.encodeToString(JsonElement.serializer(), Filler(now).course(root))
        val course = decode(normalized)
        val problems = course.validate()
        if (problems.isNotEmpty()) throw CourseFormatException(problems)
        return ReadCourse(course)
    }

    /** The course as a file: indented, in the way this app writes a course. */
    fun write(course: Course): String = ContentJson.encode(Course.serializer(), course)

    /**
     * Reads a course this app saved; such a document is trusted and isn't checked again. [minAppVersion] is what the course was stamped
     * with: the migrations of [CourseMigrations] for versions after it are applied first, to the document in memory.
     */
    fun readStored(text: String, minAppVersion: AppVersion?, migrations: List<CourseMigration> = CourseMigrations.ALL): Course {
        val root = CourseMigrations.apply(withoutFormatVersion(parse(text)), minAppVersion, migrations)
        val json = ContentJson.strict.encodeToString(JsonElement.serializer(), root)
        return decode(json).copy(minAppVersion = minAppVersion)
    }

    /** The old number of the format, which documents of earlier versions of the app carry; nothing reads it any more. */
    private fun withoutFormatVersion(root: JsonObject) = if ("formatVersion" in root) JsonObject(root - "formatVersion") else root

    private fun parse(text: String): JsonObject {
        val element = try {
            ContentJson.strict.parseToJsonElement(text)
        } catch (e: SerializationException) {
            throw CourseFormatException(listOf(Problem(Path.ROOT, "not valid JSON: ${e.message?.lineSequence()?.first()}")))
        }
        return element as? JsonObject ?: throw CourseFormatException(listOf(Problem(Path.ROOT, "a course file must be a JSON object")))
    }

    private fun decode(text: String): Course = try {
        ContentJson.decode(Course.serializer(), text)
    } catch (e: ContentFormatException) {
        throw CourseFormatException(listOf(e.problem))
    }

    /** Gives every object that needs an id a unique one, and sets the document fields an import resets (the time; the version stays as the file has it). */
    private class Filler(private val now: Instant) {
        private val seen = mutableSetOf<Uuid>()

        fun course(root: JsonObject): JsonObject {
            val withFields = JsonObject(
                root.withId() + mapOf(
                    "createdAt" to (root["createdAt"] ?: JsonPrimitive(now.toString())),
                    "updatedAt" to JsonPrimitive(now.toString()),
                ),
            )
            return withFields
                .mapKey("units") { units -> units.objects { it.withId().mapKey("topics") { topics -> topics.objects(::topic) } } }
                .mapKey("topics") { it.objects(::topic) }
        }

        private fun topic(topic: JsonObject) = topic.withId().mapKey("exercises") { exercises -> exercises.objects { it.withId() } }

        private fun JsonObject.withId(): JsonObject {
            val own = (this["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { runCatching { Uuid.parse(it) }.getOrNull() }
            val id = own?.takeIf { seen.add(it) } ?: generateSequence { Uuid.random() }.first { seen.add(it) }
            return JsonObject(mapOf("id" to JsonPrimitive(id.toString())) + (this - "id"))
        }

        private fun JsonObject.mapKey(key: String, transform: (JsonElement) -> JsonElement): JsonObject =
            this[key]?.let { JsonObject(this + (key to transform(it))) } ?: this

        private fun JsonElement.objects(transform: (JsonObject) -> JsonObject): JsonElement =
            if (this is JsonArray) JsonArray(map { (it as? JsonObject)?.let(transform) ?: it }) else this
    }
}
