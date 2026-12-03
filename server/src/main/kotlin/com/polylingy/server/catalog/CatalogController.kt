package com.polylingy.server.catalog

import com.polylingy.server.auth.api.currentUser
import com.polylingy.server.web.ApiException
import com.polylingy.server.web.Audit
import jakarta.servlet.http.HttpServletRequest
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

data class CatalogEntryWire(val id: UUID, val name: String, val version: Int, val hash: String, val minAppVersion: String, val publishedAt: Instant)
data class CatalogPageWire(val courses: List<CatalogEntryWire>, val next: UUID?)
data class CatalogCourseWire(val id: UUID, val name: String, val version: Int, val hash: String, val minAppVersion: String, val publishedAt: Instant, val json: String)
data class PublishWire(val courseId: UUID, val version: Int, val status: String)
data class TokenRequest(val name: String = "publishing")
data class TokenWire(val id: UUID, val name: String, val createdAt: Instant, val revoked: Boolean)
data class NewTokenWire(val id: UUID, val name: String, val token: String)

private fun CatalogEntry.wire() = CatalogEntryWire(id, name, version, hash, minAppVersion, publishedAt)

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
    fun download(@PathVariable id: UUID): ResponseEntity<ByteArray> {
        val (name, bytes) = catalog.download(id) ?: throw notFound(id)
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString()).body(bytes)
    }
}

private fun notFound(id: UUID) = ApiException(HttpStatus.NOT_FOUND, "not-found", "No course $id in the catalog")

/** Tokens of publishing, made and revoked by a signed-in person (an ordinary session). */
@RestController
@RequestMapping("/api/v1/tokens")
class TokenController(private val tokens: TokenService) {
    @PostMapping
    fun create(request: HttpServletRequest, @RequestBody(required = false) body: TokenRequest?): NewTokenWire {
        val name = body?.name ?: "publishing"
        val (id, token) = tokens.create(request.currentUser().userId, name)
        Audit.record("token-created", request.currentUser().userId, "token" to id)
        return NewTokenWire(id, name, token)
    }

    @GetMapping
    fun list(request: HttpServletRequest) = tokens.list(request.currentUser().userId).map { TokenWire(it.id, it.name, it.createdAt, it.revoked) }

    @DeleteMapping("/{id}")
    fun revoke(request: HttpServletRequest, @PathVariable id: UUID): ResponseEntity<Void> =
        if (tokens.revoke(request.currentUser().userId, id)) {
            Audit.record("token-revoked", request.currentUser().userId, "token" to id)
            ResponseEntity.noContent().build()
        } else throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such token")
}

/** Publishing and deleting, with a token of publishing (see [PublishAuthFilter]). */
@RestController
@RequestMapping("/api/v1/publish")
class PublishController(private val catalog: CatalogService) {
    @PutMapping
    fun publish(request: HttpServletRequest, @RequestBody upload: ByteArray, @RequestParam(required = false) code: String?): ResponseEntity<Any> {
        if (upload.isEmpty()) throw ApiException(HttpStatus.BAD_REQUEST, "empty", "The body is the course file")
        val user = request.publisher()
        return when (val r = catalog.publish(user, upload, code)) {
            is PublishResult.Published -> Audit.record("course-published", user, "course" to r.courseId, "version" to r.version, "bytes" to upload.size)
                .let { ResponseEntity.status(HttpStatus.CREATED).body(PublishWire(r.courseId, r.version, "published")) }
            is PublishResult.Unchanged -> ResponseEntity.ok(PublishWire(r.courseId, r.version, "unchanged"))
            is PublishResult.NeedsConfirmation -> confirmation(r)
        }
    }

    @DeleteMapping("/{courseId}")
    fun delete(request: HttpServletRequest, @PathVariable courseId: UUID, @RequestParam(required = false) code: String?): ResponseEntity<Any> =
        when (val r = catalog.delete(request.publisher(), courseId, code)) {
            null -> throw notFound(courseId)
            is PublishResult.NeedsConfirmation -> confirmation(r)
            else -> { Audit.record("course-deleted", request.publisher(), "course" to courseId); ResponseEntity.noContent().build() }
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
