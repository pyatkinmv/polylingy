package com.polylingy.server.catalog

import com.polylingy.server.auth.api.currentUser
import com.polylingy.server.web.ApiException
import com.polylingy.server.web.Audit
import jakarta.servlet.http.HttpServletRequest
import org.springframework.core.io.InputStreamResource
import org.springframework.core.io.Resource
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

data class CatalogEntryWire(val id: UUID, val name: String, val version: Int, val hash: String, val minAppVersion: String, val publishedAt: Instant, val cover: String? = null)
data class CatalogPageWire(val courses: List<CatalogEntryWire>, val next: UUID?)
data class CatalogCourseWire(val id: UUID, val name: String, val version: Int, val hash: String, val minAppVersion: String, val publishedAt: Instant, val json: String)
/** A topic to add: [topic] as a topic of a course file (ids may be left out), to [unitId] (none: a course without units), onto the course version whose hash is [baseHash]. */
data class AddTopicRequest(val unitId: UUID? = null, val topic: tools.jackson.databind.JsonNode? = null, val baseHash: String = "")
data class TopicAddedWire(val courseId: UUID, val version: Int, val hash: String, val topicId: UUID)
data class PublishWire(val courseId: UUID, val version: Int, val status: String)

private fun CatalogEntry.wire() = CatalogEntryWire(id, name, version, hash, minAppVersion, publishedAt, cover)

/** A cover as it travels: its file name (made of its hash, so it never changes) and its bytes in base64. */
data class CoverWire(val cover: String, val data: String)

/** The cover of a course, kept in the store under the hash of its bytes. */
class StoredCover(val name: String, val bytes: ByteArray)

/**
 * The covers of many courses in one answer (D40): the client asks for the ids whose cover it does not have yet, at most [MAX_IDS] at a time,
 * and keeps what it gets under the file name. Open to everyone, like the catalog.
 */
@RestController
@RequestMapping("/api/v1/catalog/covers")
class CoversController(private val catalog: CatalogService) {
    @GetMapping
    fun covers(@RequestParam ids: List<UUID>): Map<UUID, CoverWire> {
        if (ids.size !in 1..MAX_IDS) throw ApiException(HttpStatus.BAD_REQUEST, "invalid-ids", "ids is from 1 to $MAX_IDS course ids")
        return catalog.covers(ids).mapValues { (_, c) -> CoverWire(c.name, java.util.Base64.getEncoder().encodeToString(c.bytes)) }
    }

    companion object {
        const val MAX_IDS = 50
    }
}

/** What a client of the catalog sees: open to everyone, only public courses (docs/server-i3-plan.md, section 4). */
@RestController
@RequestMapping("/api/v1/catalog/courses")
class CatalogController(private val catalog: CatalogService) {
    @GetMapping
    fun list(@RequestParam(required = false) after: UUID?, @RequestParam(defaultValue = "50") limit: Int): CatalogPageWire {
        if (limit !in 1..200) throw ApiException(HttpStatus.BAD_REQUEST, "invalid-limit", "limit is from 1 to 200")
        val page = catalog.list(after, limit)
        return CatalogPageWire(page.courses.map { it.wire() }, page.next)
    }

    @GetMapping("/{id}")
    fun get(@PathVariable id: UUID): CatalogCourseWire {
        val c = catalog.get(id) ?: throw notFound(id)
        return with(c.entry) { CatalogCourseWire(this.id, name, version, hash, minAppVersion, publishedAt, c.json) }
    }

    @GetMapping("/{id}/download")
    fun download(@PathVariable id: UUID, @RequestParam(required = false) version: Int?): ResponseEntity<Resource> {
        val file = catalog.download(id, version) ?: throw notFound(id)
        // Sent as it is read: a course may be 400 MB, and the server does not hold it.
        val body = object : InputStreamResource(file.stream) {
            override fun contentLength() = file.size
            override fun getFilename() = file.fileName
        }
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).contentLength(file.size)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName).build().toString()).body(body)
    }
}

private fun notFound(id: UUID) = ApiException(HttpStatus.NOT_FOUND, "not-found", "No course $id in the catalog")

/** Publishing and deleting: a session of a person who may publish (`users.can_publish`), and only their own courses. */
@RestController
@RequestMapping("/api/v1/publish")
class PublishController(private val catalog: CatalogService) {
    private fun publisher(request: HttpServletRequest) = request.currentUser().userId.also(catalog::requirePublisher)

    @PutMapping
    fun publish(request: HttpServletRequest, @RequestParam(required = false) code: String?): ResponseEntity<Any> {
        val user = publisher(request)
        // The body goes to a file as it arrives, never into memory: a course file may be 400 MB (D26).
        val upload = java.nio.file.Files.createTempFile(CatalogService.TEMP_PREFIX, CatalogService.TEMP_SUFFIX)
        try {
            val size = receive(request.inputStream, upload)
            if (size == 0L) throw ApiException(HttpStatus.BAD_REQUEST, "empty", "The body is the course file")
            return when (val r = catalog.publish(user, upload, code)) {
                is PublishResult.Published -> Audit.record("course-published", user, "course" to r.courseId, "version" to r.version, "bytes" to size)
                    .let { ResponseEntity.status(HttpStatus.CREATED).body(PublishWire(r.courseId, r.version, "published")) }
                is PublishResult.Unchanged -> ResponseEntity.ok(PublishWire(r.courseId, r.version, "unchanged"))
                is PublishResult.NeedsConfirmation -> confirmation(r)
            }
        } finally {
            java.nio.file.Files.deleteIfExists(upload)
        }
    }

    /** Copies the request body to [target] in pieces; a body with no declared length is stopped here when it grows past the limit. */
    private fun receive(body: java.io.InputStream, target: java.nio.file.Path): Long {
        var total = 0L
        java.nio.file.Files.newOutputStream(target).use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = body.read(buffer)
                if (n < 0) break
                total += n
                if (total > com.polylingy.server.web.RequestLimitFilter.MAX_COURSE_FILE) {
                    throw ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "too-large", "The request is larger than ${com.polylingy.server.web.RequestLimitFilter.MAX_COURSE_FILE / (1024 * 1024)} MB")
                }
                out.write(buffer, 0, n)
            }
        }
        return total
    }

    /** Adds a topic to the end of a unit of the author's own course: a new version of it. The caller says which version it holds (`baseHash`); a changed course is refused (409). */
    @PostMapping("/{courseId}/topics")
    fun addTopic(request: HttpServletRequest, @PathVariable courseId: UUID, @RequestBody body: AddTopicRequest): ResponseEntity<Any> {
        val user = publisher(request)
        val topic = body.topic?.takeIf { it.isObject }?.let { kotlinx.serialization.json.Json.parseToJsonElement(it.toString()) as? kotlinx.serialization.json.JsonObject } ?: throw ApiException(HttpStatus.BAD_REQUEST, "invalid-topic", "topic is a topic of a course file")
        val added = catalog.addTopic(user, courseId, body.unitId, topic, body.baseHash)
        Audit.record("course-topic-added", user, "course" to courseId, "version" to added.version)
        return ResponseEntity.status(HttpStatus.CREATED).body(TopicAddedWire(added.courseId, added.version, added.hash, added.topicId))
    }

    @DeleteMapping("/{courseId}")
    fun delete(request: HttpServletRequest, @PathVariable courseId: UUID, @RequestParam(required = false) code: String?): ResponseEntity<Any> =
        when (val r = catalog.delete(publisher(request), courseId, code)) {
            null -> throw notFound(courseId)
            is PublishResult.NeedsConfirmation -> confirmation(r)
            else -> { Audit.record("course-deleted", publisher(request), "course" to courseId); ResponseEntity.noContent().build() }
        }

    private fun confirmation(r: PublishResult.NeedsConfirmation): ResponseEntity<Any> = ResponseEntity.status(HttpStatus.CONFLICT)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(
            com.polylingy.server.web.problem(
                HttpStatus.CONFLICT, "confirmation-required",
                if (r.kind == CatalogService.KIND_DELETE) "Deleting the course loses all its ids; repeat with the code" else "The new file lacks ${r.removed.size} id(s) that learners' progress may rely on; repeat with the code to publish anyway",
                mapOf("kind" to r.kind, "code" to r.code, "removedIds" to r.removed),
            ),
        )
}
