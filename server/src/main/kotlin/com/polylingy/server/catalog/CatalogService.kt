package com.polylingy.server.catalog

import com.polylingy.content.Problem
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.Course
import com.polylingy.core.content.CourseFormatException
import com.polylingy.core.content.CourseJson
import com.polylingy.core.content.MAX_COVER_BYTES
import com.polylingy.core.content.covers
import com.polylingy.core.content.ids
import com.polylingy.core.content.media
import com.polylingy.server.files.api.FileStore
import com.polylingy.server.web.ApiException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.info.BuildProperties
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.util.Base64
import java.util.UUID
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/** A course archive being read: its file name for the download, its [size] and the bytes as a [stream] the caller closes. */
class CourseDownload(val fileName: String, val size: Long, val stream: java.io.InputStream)

/**
 * The hash of a file the way the first version of the server made it: of the text that the bytes make read as Latin-1, taken as UTF-8
 * (so every byte from 0x80 up becomes two). Made as a stream, so a file of 100 MB is never held; what it gives is the same, and so courses
 * published before still show as "unchanged" when the same file comes again.
 */
internal fun latin1Hash(bytes: java.io.InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val input = ByteArray(64 * 1024)
    val out = ByteArray(input.size * 2)
    while (true) {
        val n = bytes.read(input)
        if (n < 0) break
        var o = 0
        for (i in 0 until n) {
            val c = input[i].toInt() and 0xFF
            if (c < 0x80) out[o++] = c.toByte()
            else { out[o++] = (0xC0 or (c shr 6)).toByte(); out[o++] = (0x80 or (c and 0x3F)).toByte() }
        }
        digest.update(out, 0, o)
    }
    return Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest())
}

/** A course as the catalog lists it. */
data class CatalogEntry(val id: UUID, val name: String, val version: Int, val hash: String, val minAppVersion: String, val publishedAt: Instant, val cover: String? = null)

/** The latest version of a course with its document ([json] is `course.json` exactly as the server stored it). */
data class CatalogCourse(val entry: CatalogEntry, val slug: String, val json: String)

data class CatalogPage(val courses: List<CatalogEntry>, val next: UUID?)

/** A topic added to a course: the new [version] and its [hash] (the client compares it with the course it then gets), and the new topic's [topicId]. */
data class TopicAdded(val courseId: UUID, val version: Int, val hash: String, val topicId: UUID)

sealed interface PublishResult {
    data class Published(val courseId: UUID, val version: Int) : PublishResult
    data class Unchanged(val courseId: UUID, val version: Int) : PublishResult

    /** The request would lose [removed] ids (or delete the course); repeating it with [code] goes through. */
    data class NeedsConfirmation(val kind: String, val code: String, val removed: List<UUID>) : PublishResult
}

/**
 * Publishing and the catalog (docs/server-and-sync.md, section 13.1; tables `courses`, `course_versions`, `confirm_codes`). The author's file is
 * read strictly by the code of this server, which also stamps the course with its own version as the first app that can read it (D22).
 * What every course keeps visible to everyone is decided in one place, [VISIBLE].
 */
@Service
class CatalogService(
    private val db: JdbcClient,
    private val files: FileStore,
    private val clock: Clock,
    buildProperties: ObjectProvider<BuildProperties>,
) {
    private val random = SecureRandom()
    private val appVersion = buildProperties.ifAvailable?.version?.let(AppVersion::parseOrNull) ?: AppVersion.ZERO

    private fun hash(text: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

    private fun now() = kotlin.time.Instant.fromEpochMilliseconds(clock.millis())

    /** Publishing is for people with the flag only; everyone else is refused whatever they upload. */
    fun requirePublisher(userId: UUID) {
        val may = db.sql("SELECT can_publish FROM users WHERE id = :id").param("id", userId).query(Boolean::class.java).optional().orElse(false)
        if (!may) throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "This account may not publish courses")
    }

    // reading

    fun list(after: UUID?, limit: Int): CatalogPage {
        val rows = db.sql(
            """SELECT c.id, c.name, v.version, v.hash, v.min_app_version, v.published_at, v.cover
               FROM courses c JOIN course_versions v ON v.course_id = c.id AND v.version = (SELECT max(version) FROM course_versions WHERE course_id = c.id)
               WHERE $VISIBLE AND (CAST(:after AS uuid) IS NULL OR c.id > CAST(:after AS uuid)) ORDER BY c.id LIMIT :limit""",
        ).param("after", after, java.sql.Types.OTHER).param("limit", limit + 1).query { rs, _ -> entry(rs) }.list()
        return CatalogPage(rows.take(limit), if (rows.size > limit) rows[limit - 1].id else null)
    }

    fun get(id: UUID): CatalogCourse? =
        db.sql(
            """SELECT c.id, c.name, c.slug, v.version, v.hash, v.min_app_version, v.published_at, v.cover, v.body
               FROM courses c JOIN course_versions v ON v.course_id = c.id AND v.version = (SELECT max(version) FROM course_versions WHERE course_id = c.id)
               WHERE $VISIBLE AND c.id = :id""",
        ).param("id", id).query { rs, _ -> CatalogCourse(entry(rs), rs.getString("slug"), rs.getString("body")) }.optional().orElse(null)

    /** The whole course as a zip (the latest version, or [version]) read as a stream, or null (also for a version that has no file: published before D39). */
    fun download(id: UUID, version: Int? = null): CourseDownload? {
        get(id) ?: return null
        val row = db.sql(
            """SELECT c.slug, v.version, v.file_key FROM courses c JOIN course_versions v ON v.course_id = c.id
               WHERE c.id = :id AND v.version = COALESCE(:version, (SELECT max(version) FROM course_versions WHERE course_id = c.id))""",
        ).param("id", id).param("version", version, java.sql.Types.INTEGER)
            .query { rs, _ -> Triple(rs.getString("slug"), rs.getInt("version"), rs.getString("file_key")) }.optional().orElse(null) ?: return null
        val file = files.open(row.third ?: return null) ?: return null
        return CourseDownload("${row.first}_v${row.second}.zip", file.size, file.stream)
    }

    private fun entry(rs: java.sql.ResultSet) = CatalogEntry(
        UUID.fromString(rs.getString("id")), rs.getString("name"), rs.getInt("version"), rs.getString("hash"),
        rs.getString("min_app_version"), rs.getTimestamp("published_at").toInstant(), rs.getString("cover"),
    )

    /** The covers of these courses (their latest versions): course id to the file name and its bytes; a course with no cover is left out. */
    fun covers(ids: List<UUID>): Map<UUID, StoredCover> {
        if (ids.isEmpty()) return emptyMap()
        val rows = db.sql(
            """SELECT c.id, v.cover FROM courses c JOIN course_versions v ON v.course_id = c.id AND v.version = (SELECT max(version) FROM course_versions WHERE course_id = c.id)
               WHERE $VISIBLE AND v.cover IS NOT NULL AND c.id IN (:ids)""",
        ).param("ids", ids).query { rs, _ -> UUID.fromString(rs.getString("id")) to rs.getString("cover") }.list()
        return rows.mapNotNull { (id, name) -> files.get(coverKey(name))?.let { id to StoredCover(name, it) } }.toMap()
    }

    // publishing

    @Transactional
    fun publish(userId: UUID, upload: java.nio.file.Path, code: String?): PublishResult {
        val archive = try {
            CourseArchive.open(upload)
        } catch (e: ArchiveTooLarge) {
            throw ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "too-large", e.message!!)
        } ?: throw invalid(listOf("the archive has no ${CourseArchive.COURSE_FILE}"))
        try {
            return publish(userId, archive, code)
        } catch (e: ArchiveTooLarge) {
            throw ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "too-large", e.message!!)
        } finally {
            archive.close()
        }
    }

    private fun publish(userId: UUID, archive: CourseArchive, code: String?): PublishResult {
        val course = readStrictly(archive)
        val id = course.id.toJavaUuid()

        val contentHash = contentHash(course, archive)
        val (ownerId, deletedAt) = lock(id, userId, course) ?: throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "The course ${course.id} belongs to someone else")
        if (ownerId != userId) throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "The course ${course.id} belongs to someone else")

        val last = lastVersion(id)
        if (deletedAt != null) db.sql("UPDATE courses SET deleted_at = NULL WHERE id = :id").param("id", id).update()
        if (last != null && last.hash == contentHash) return PublishResult.Unchanged(id, last.version)

        if (last != null) {
            val before = CourseJson.readStored(last.body, AppVersion.parseOrNull(last.minAppVersion)).ids().toSet()
            val removed = (before - course.ids().toSet()).map { it.toJavaUuid() }
            if (removed.isNotEmpty() && !consume(code, userId, id, KIND_IDS_REMOVED, contentHash)) {
                return PublishResult.NeedsConfirmation(KIND_IDS_REMOVED, issue(userId, id, KIND_IDS_REMOVED, contentHash), removed)
            }
        }

        return store(id, course, archive, contentHash, last)
    }

    /** Writes the next version of the course after [last] (none: the first): its row, its name and its whole archive. */
    private fun store(id: UUID, course: Course, archive: CourseArchive, contentHash: String, last: Stored?): PublishResult.Published {
        val version = (last?.version ?: 0) + 1
        val stamped = CourseJson.write(course.copy(version = version, updatedAt = now(), minAppVersion = appVersion))
        val key = versionKey(slugOf(id), version)
        val cover = storeCover(course, archive)
        db.sql("INSERT INTO course_versions(course_id, version, hash, min_app_version, body, file_key, cover) VALUES (:id, :v, :h, :m, :b, :k, :c)")
            .param("id", id).param("v", version).param("h", contentHash).param("m", appVersion.toString()).param("b", stamped).param("k", key).param("c", cover).update()
        db.sql("UPDATE courses SET name = :n WHERE id = :id").param("n", course.name).param("id", id).update()
        // The archive is written to a file and sent from it: held in memory it took more than the heap of the server has (a course of 40 MB).
        val temp = java.nio.file.Files.createTempFile(TEMP_PREFIX, TEMP_SUFFIX)
        try {
            java.nio.file.Files.newOutputStream(temp).buffered().use { archive.writeZip(it, stamped) }
            files.put(key, temp)
        } finally {
            java.nio.file.Files.deleteIfExists(temp)
        }
        return PublishResult.Published(id, version)
    }

    /** Takes the course out of the catalog (not out of the learners' devices, D27); needs a code, as losing every id does. */
    @Transactional
    fun delete(userId: UUID, courseId: UUID, code: String?): PublishResult? {
        val row = db.sql("SELECT owner_user_id, deleted_at FROM courses WHERE id = :id FOR UPDATE").param("id", courseId)
            .query { rs, _ -> UUID.fromString(rs.getString("owner_user_id")) to (rs.getTimestamp("deleted_at") != null) }.optional().orElse(null)
        if (row == null || row.second) return null
        if (row.first != userId) throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "The course $courseId belongs to someone else")
        val last = lastVersion(courseId)!!
        if (!consume(code, userId, courseId, KIND_DELETE, last.hash)) {
            val removed = CourseJson.readStored(last.body, AppVersion.parseOrNull(last.minAppVersion)).ids().map { it.toJavaUuid() }
            return PublishResult.NeedsConfirmation(KIND_DELETE, issue(userId, courseId, KIND_DELETE, last.hash), removed)
        }
        db.sql("UPDATE courses SET deleted_at = now() WHERE id = :id").param("id", courseId).update()
        return PublishResult.Published(courseId, last.version)
    }

    /**
     * Adds [topic] (a topic of a course file, ids left out) at the end of a unit of the course (or of the course, when it has no units) as its next
     * version: the author's own course only, and only when [baseHash] is the hash of the version they hold, so a change made elsewhere is never
     * overwritten. The new version has its own whole archive (the pictures and sounds of the old one, a new `course.json`).
     */
    @Transactional
    fun addTopic(userId: UUID, courseId: UUID, unitId: UUID?, topic: JsonObject, baseHash: String): TopicAdded {
        requirePublisher(userId)
        val row = db.sql("SELECT owner_user_id, deleted_at FROM courses WHERE id = :id FOR UPDATE").param("id", courseId)
            .query { rs, _ -> UUID.fromString(rs.getString("owner_user_id")) to (rs.getTimestamp("deleted_at") != null) }.optional().orElse(null)
        if (row == null || row.second) throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No course $courseId")
        if (row.first != userId) throw ApiException(HttpStatus.FORBIDDEN, "forbidden", "The course $courseId belongs to someone else")
        val last = lastVersion(courseId)!!
        if (last.hash != baseHash) {
            throw ApiException(HttpStatus.CONFLICT, "version-conflict", "The course has changed on the server since you got it; update it first", mapOf("version" to last.version, "hash" to last.hash))
        }
        val body = withTopic(last.body, unitId, topic)
        val course = try {
            CourseJson.read(body, now()).course
        } catch (e: CourseFormatException) {
            throw ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "invalid-topic", "The topic can't be read: ${e.problems.size} problem(s)", mapOf("problems" to e.problems.map(Problem::toString).take(MAX_PROBLEMS)))
        }
        val added = (if (unitId != null) course.units.first { it.id.toJavaUuid() == unitId }.topics else course.topics).last().id.toJavaUuid()
        val key = db.sql("SELECT file_key FROM course_versions WHERE course_id = :id AND version = :v").param("id", courseId).param("v", last.version)
            .query(String::class.java).optional().orElse(null)
        val old = key?.let(files::open) ?: throw ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "no-archive", "This version of the course has no archive to add to; publish the course again first")
        val temp = java.nio.file.Files.createTempFile(TEMP_PREFIX, TEMP_SUFFIX)
        try {
            old.stream.use { java.nio.file.Files.copy(it, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
            val archive = CourseArchive.open(temp) ?: throw ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "no-archive", "The archive of this version can't be read")
            archive.use {
                val stored = store(courseId, course, it, contentHash(course, it), last)
                val hash = db.sql("SELECT hash FROM course_versions WHERE course_id = :id AND version = :v").param("id", courseId).param("v", stored.version).query(String::class.java).single()
                return TopicAdded(courseId, stored.version, hash, added)
            }
        } finally {
            java.nio.file.Files.deleteIfExists(temp)
        }
    }

    /** The document [body] with [topic] at the end of the unit [unitId], or of the course when it has no units; a wrong unit is the caller's mistake. */
    private fun withTopic(body: String, unitId: UUID?, topic: JsonObject): String {
        val root = Json.parseToJsonElement(body) as JsonObject
        val units = root["units"] as? JsonArray
        if (units.isNullOrEmpty()) {
            if (unitId != null) throw ApiException(HttpStatus.BAD_REQUEST, "no-units", "This course has no units; leave unitId out")
            return JsonObject(root + ("topics" to JsonArray(((root["topics"] as? JsonArray) ?: JsonArray(emptyList())) + topic))).toString()
        }
        if (unitId == null) throw ApiException(HttpStatus.BAD_REQUEST, "unit-required", "This course has units; say which one the topic goes to")
        val index = units.indexOfFirst { (it as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull == unitId.toString() }
        if (index < 0) throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such unit in the course")
        val unit = units[index] as JsonObject
        val changed = JsonObject(unit + ("topics" to JsonArray(((unit["topics"] as? JsonArray) ?: JsonArray(emptyList())) + topic)))
        return JsonObject(root + ("units" to JsonArray(units.toMutableList().also { it[index] = changed }))).toString()
    }

    private fun readStrictly(archive: CourseArchive): Course {
        val course = try {
            CourseJson.read(archive.json, now()).course
        } catch (e: CourseFormatException) {
            throw invalid(e.problems.map(Problem::toString))
        }
        val missing = course.media().filter { (_, src) -> !src.startsWith("https://") && !src.startsWith("http://") && src !in archive.fileNames }
        if (missing.isNotEmpty()) throw invalid(missing.map { (at, src) -> "$at: the archive has no file \"$src\"" })
        val tooBig = course.covers().filter { (_, src) -> (archive.readSmall(src, MAX_COVER_BYTES)?.size ?: 0) > MAX_COVER_BYTES }
        if (tooBig.isNotEmpty()) throw invalid(tooBig.map { (at, src) -> "$at: \"$src\" is bigger than ${MAX_COVER_BYTES / 1024} KB, a cover is at most that" })
        return course
    }

    /**
     * Puts the cover of the course (not of its units: they are seen only inside the course, from its own archive) into the store under the hash of
     * its bytes, unless it is there already, and returns its file name; null for a course with no cover.
     */
    private fun storeCover(course: Course, archive: CourseArchive): String? {
        val src = course.cover ?: return null
        val bytes = archive.readSmall(src, MAX_COVER_BYTES) ?: return null
        val name = hexHash(bytes) + "." + src.substringAfterLast('.').lowercase()
        if (!files.exists(coverKey(name))) files.put(coverKey(name), bytes)
        return name
    }

    private fun hexHash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun invalid(problems: List<String>) =
        ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "invalid-course", "The course can't be read: ${problems.size} problem(s)", mapOf("problems" to problems.take(MAX_PROBLEMS)))

    /** What the course is, whatever its writing or time stamps: the document with fixed version and times, and every file. */
    private fun contentHash(course: Course, archive: CourseArchive): String {
        val epoch = kotlin.time.Instant.fromEpochSeconds(0)
        val document = CourseJson.write(course.copy(version = 1, createdAt = epoch, updatedAt = epoch, minAppVersion = null))
        val fileHashes = ArrayList<String>()
        archive.forEachFile { name, bytes -> fileHashes += "$name:${latin1Hash(bytes)}" }
        return hash(document + "\n" + fileHashes.joinToString("\n"))
    }

    /** Takes (creating when new) the row of the course and holds it for the transaction; owner and deletion mark, or null if it is gone. */
    private fun lock(id: UUID, userId: UUID, course: Course): Pair<UUID, java.sql.Timestamp?>? {
        db.sql("INSERT INTO courses(id, slug, name, owner_user_id) VALUES (:id, :s, :n, :u) ON CONFLICT (id) DO NOTHING")
            .param("id", id).param("s", freeSlug(slug(course.name))).param("n", course.name).param("u", userId).update()
        return db.sql("SELECT owner_user_id, deleted_at FROM courses WHERE id = :id FOR UPDATE").param("id", id)
            .query { rs, _ -> UUID.fromString(rs.getString("owner_user_id")) to rs.getTimestamp("deleted_at") }.optional().orElse(null)
    }

    private class Stored(val version: Int, val hash: String, val minAppVersion: String, val body: String)

    private fun lastVersion(id: UUID): Stored? =
        db.sql("SELECT version, hash, min_app_version, body FROM course_versions WHERE course_id = :id ORDER BY version DESC LIMIT 1").param("id", id)
            .query { rs, _ -> Stored(rs.getInt("version"), rs.getString("hash"), rs.getString("min_app_version"), rs.getString("body")) }.optional().orElse(null)

    private fun issue(userId: UUID, courseId: UUID, kind: String, contentHash: String): String {
        val code = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(18).also(random::nextBytes))
        db.sql("INSERT INTO confirm_codes(code_hash, user_id, course_id, kind, content_hash, expires_at) VALUES (:h, :u, :c, :k, :ch, :e)")
            .param("h", hash(code)).param("u", userId).param("c", courseId).param("k", kind).param("ch", contentHash)
            .param("e", java.sql.Timestamp.from(clock.instant().plusSeconds(CODE_LIFETIME_SECONDS))).update()
        return code
    }

    /** Uses up the code if it is the user's, for this course, kind and content, and still alive. */
    private fun consume(code: String?, userId: UUID, courseId: UUID, kind: String, contentHash: String): Boolean =
        code != null && db.sql(
            """UPDATE confirm_codes SET used_at = now() WHERE code_hash = :h AND user_id = :u AND course_id = :c AND kind = :k AND content_hash = :ch
               AND used_at IS NULL AND expires_at > :now""",
        ).param("h", hash(code)).param("u", userId).param("c", courseId).param("k", kind).param("ch", contentHash)
            .param("now", java.sql.Timestamp.from(clock.instant())).update() > 0

    /** Where the archive of a version lives: readable, and never changed after it was written (D39). */
    private fun coverKey(name: String) = "covers/$name"

    private fun versionKey(slug: String, version: Int) = "courses/$slug/v$version.zip"

    /** The slug is given once, at the first publication, and stays whatever the course is called later: the paths of its files hold it. */
    private fun slugOf(id: UUID): String = db.sql("SELECT slug FROM courses WHERE id = :id").param("id", id).query(String::class.java).single()

    private fun freeSlug(base: String): String =
        generateSequence(1) { it + 1 }.map { if (it == 1) base else "${base}_$it" }
            .first { candidate -> db.sql("SELECT count(*) FROM courses WHERE slug = :s").param("s", candidate).query(Int::class.java).single() == 0 }

    private fun slug(name: String) = name.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').ifEmpty { "course" }.take(60)

    companion object {
        /** The one place that says which courses everyone may see (docs/server-and-sync.md, section 12). */
        private const val VISIBLE = "c.deleted_at IS NULL AND c.visibility = 'public'"
        /** The temporary archive of a publication; [TempArchiveSweeper] removes what a killed process left. */
        const val TEMP_PREFIX = "polylingy-course-"
        const val TEMP_SUFFIX = ".zip"
        const val KIND_IDS_REMOVED = "ids-removed"
        const val KIND_DELETE = "delete"
        private const val CODE_LIFETIME_SECONDS = 3600L
        private const val MAX_PROBLEMS = 100
    }
}
