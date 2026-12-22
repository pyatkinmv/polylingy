package com.polylingy.server

import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Publishing and the catalog against the real server: sessions with the right to publish, strict reading, versions, confirmation codes, ownership, files. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["polylingy.auth.dev-login=true", "polylingy.files.dir=build/test-files"],
)
class CatalogApiTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:16")
    }

    @LocalServerPort private var port = 0
    private val http = HttpClient.newHttpClient()

    private fun call(method: String, path: String, body: ByteArray? = null, token: String? = null, json: Boolean = false): HttpResponse<ByteArray> {
        val b = HttpRequest.newBuilder(URI("http://localhost:$port/api/v1$path")).method(method, body?.let(HttpRequest.BodyPublishers::ofByteArray) ?: HttpRequest.BodyPublishers.noBody())
        if (json) b.header("Content-Type", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray())
    }

    private fun text(r: HttpResponse<ByteArray>) = String(r.body())
    private fun field(r: HttpResponse<ByteArray>, name: String) = Regex(""""$name":"([^"]+)"""").find(text(r))!!.groupValues[1]

    private fun signIn(admin: Boolean) =
        field(call("POST", "/auth/dev", """{"email":"${UUID.randomUUID()}@example.com","deviceId":"${UUID.randomUUID()}","role":"${if (admin) "admin" else "user"}"}""".toByteArray(), json = true), "sessionToken")

    /** A signed-in person: an admin, who may publish (or, with [admin] false, an ordinary user, who may not). */
    private inner class Author(admin: Boolean = true) {
        val token = signIn(admin)
        fun publish(file: ByteArray, code: String? = null) = call("PUT", "/publish" + (code?.let { "?code=$it" } ?: ""), file, token)
        fun delete(id: UUID, code: String? = null) = call("DELETE", "/publish/$id" + (code?.let { "?code=$it" } ?: ""), token = token)
    }

    private val topicA = UUID.randomUUID()
    private val topicB = UUID.randomUUID()
    private val exerciseA = UUID.randomUUID()
    private val exerciseB = UUID.randomUUID()

    private fun course(id: UUID, name: String = "Course", answer: String = "x", withB: Boolean = true, picture: String? = null, cover: String? = null): ByteArray {
        val coverField = cover?.let { """"cover": "$it",""" } ?: ""
        val aside = picture?.let { """"aside": { "image": { "src": "$it", "alt": "a picture" } },""" } ?: ""
        val b = if (withB) """, { "id": "$topicB", "title": "B", "exercises": [ { "id": "$exerciseB", "type": "gaps", "items": [ { "text": "{{y}}" } ] } ] }""" else ""
        return """{ "id": "$id", "name": "$name", $coverField
            "topics": [ { "id": "$topicA", "title": "A", "exercises": [ { "id": "$exerciseA", "type": "gaps", $aside "items": [ { "text": "{{$answer}}" } ] } ] } $b ] }""".toByteArray()
    }

    private fun zip(json: ByteArray, files: Map<String, ByteArray> = emptyMap()): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("course.json")); z.write(json); z.closeEntry()
            files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
        }
        return out.toByteArray()
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val files = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z -> generateSequence { z.nextEntry }.forEach { files[it.name] = z.readAllBytes() } }
        return files
    }

    @Test fun aNewCourseIsVersionOneThenTheSameFileAgainChangesNothing() {
        val author = Author(); val id = UUID.randomUUID()
        val first = author.publish(course(id))
        assertEquals(201, first.statusCode(), text(first))
        assertTrue(text(first).contains(""""version":1"""))
        val again = author.publish(course(id))
        assertEquals(200, again.statusCode())
        assertTrue(text(again).contains(""""status":"unchanged""""))
        val changed = author.publish(course(id, answer = "z"))
        assertEquals(201, changed.statusCode())
        assertTrue(text(changed).contains(""""version":2"""))
    }

    @Test fun theCatalogOffersTheLatestVersionToAnyoneAndStampsItWithTheServersVersion() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(course(id, "Spanish")); author.publish(course(id, "Spanish 2", answer = "q"))
        val got = call("GET", "/catalog/courses/$id")
        assertEquals(200, got.statusCode())
        assertTrue(text(got).contains(""""version":2"""))
        assertTrue(Regex(""""minAppVersion":"\d+\.\d+\.\d+"""").containsMatchIn(text(got)), text(got))
        assertNotEquals("0.0.0", field(got, "minAppVersion"), "the server knows its own version")
        assertTrue(text(call("GET", "/catalog/courses?limit=200")).contains(id.toString()))
        val download = call("GET", "/catalog/courses/$id/download")
        assertEquals("application/zip", download.headers().firstValue("Content-Type").get())
        assertTrue(download.headers().firstValue("Content-Disposition").get().contains("spanish_v2.zip"), "the slug stays what the first publication gave, whatever the course is called later")
        assertEquals(listOf("course.json"), unzip(download.body()).keys.toList())
    }

    @Test fun everyVersionKeepsItsOwnWholeArchiveAndCanBeDownloaded() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(zip(course(id, "Versions Kept", picture = "images/a.png"), mapOf("images/a.png" to byteArrayOf(1))))
        author.publish(zip(course(id, "Versions Kept", picture = "images/a.png"), mapOf("images/a.png" to byteArrayOf(2))))
        val first = call("GET", "/catalog/courses/$id/download?version=1")
        assertEquals(200, first.statusCode())
        assertTrue(first.headers().firstValue("Content-Disposition").get().contains("versions_kept_v1.zip"))
        assertEquals(listOf<Byte>(1), unzip(first.body()).getValue("images/a.png").toList(), "the picture of version 1, not of the latest")
        val latest = call("GET", "/catalog/courses/$id/download")
        assertTrue(latest.headers().firstValue("Content-Disposition").get().contains("versions_kept_v2.zip"))
        assertEquals(listOf<Byte>(2), unzip(latest.body()).getValue("images/a.png").toList())
        assertEquals(404, call("GET", "/catalog/courses/$id/download?version=3").statusCode())
    }

    @Test fun aBigPictureTravelsThereAndBackByteForByte() {
        val author = Author(); val id = UUID.randomUUID()
        val big = kotlin.random.Random(3).nextBytes(20 * 1024 * 1024)
        assertEquals(201, author.publish(zip(course(id, "Big Picture", picture = "images/big.bin"), mapOf("images/big.bin" to big))).statusCode())
        val download = call("GET", "/catalog/courses/$id/download")
        assertEquals(200, download.statusCode())
        assertEquals(download.body().size.toString(), download.headers().firstValue("Content-Length").get())
        assertTrue(unzip(download.body()).getValue("images/big.bin").contentEquals(big))
        assertEquals(200, author.publish(zip(course(id, "Big Picture", picture = "images/big.bin"), mapOf("images/big.bin" to big))).statusCode(), "the same again is unchanged")
    }

    @Test fun twoCoursesWithTheSameNameGetDifferentSlugsAndSoDifferentFiles() {
        val author = Author(); val a = UUID.randomUUID(); val b = UUID.randomUUID()
        author.publish(course(a, "Same Name")); author.publish(course(b, "Same Name"))
        val nameA = call("GET", "/catalog/courses/$a/download").headers().firstValue("Content-Disposition").get()
        val nameB = call("GET", "/catalog/courses/$b/download").headers().firstValue("Content-Disposition").get()
        assertNotEquals(nameA, nameB)
        assertTrue(nameB.contains("same_name_") && nameB.contains("_v1.zip"), nameB)
    }

    @Test fun picturesTravelInTheArchiveAndAMissingOneIsRefused() {
        val author = Author(); val id = UUID.randomUUID()
        val missing = author.publish(zip(course(id, picture = "images/a.png")))
        assertEquals(422, missing.statusCode())
        assertTrue(text(missing).contains("images/a.png"), text(missing))
        val ok = author.publish(zip(course(id, picture = "images/a.png"), mapOf("images/a.png" to byteArrayOf(1, 2, 3))))
        assertEquals(201, ok.statusCode(), text(ok))
        val files = unzip(call("GET", "/catalog/courses/$id/download").body())
        assertEquals(setOf("course.json", "images/a.png"), files.keys)
        assertEquals(listOf<Byte>(1, 2, 3), files.getValue("images/a.png").toList())
        assertEquals(200, author.publish(zip(course(id, picture = "images/a.png"), mapOf("images/a.png" to byteArrayOf(1, 2, 3)))).statusCode(), "the same again")
        assertEquals(201, author.publish(zip(course(id, picture = "images/a.png"), mapOf("images/a.png" to byteArrayOf(9)))).statusCode(), "another picture is another version")
    }

    @Test fun aCoverIsKeptOnceByItsHashListedAndServedInABatch() {
        val author = Author(); val id = UUID.randomUUID(); val other = UUID.randomUUID()
        val png = ByteArray(3000) { (it * 7).toByte() }
        assertEquals(201, author.publish(zip(course(id, cover = "images/my-logo.png"), mapOf("images/my-logo.png" to png))).statusCode())
        assertEquals(201, author.publish(zip(course(other), emptyMap())).statusCode())
        val coverOf = { Regex(""""id":"$id".*?"cover":"([^"]+)"""").find(text(call("GET", "/catalog/courses")))!!.groupValues[1] }
        val name = coverOf()
        assertTrue(name.endsWith(".png") && name.length > 20, name)
        // A new version with the same picture keeps the very same file: nothing is stored twice.
        assertEquals(201, author.publish(zip(course(id, answer = "z", cover = "images/my-logo.png"), mapOf("images/my-logo.png" to png))).statusCode())
        assertEquals(name, coverOf())
        val batch = call("GET", "/catalog/covers?ids=$id,$other,${UUID.randomUUID()}")
        assertEquals(200, batch.statusCode(), text(batch))
        assertTrue(text(batch).contains(name))
        assertTrue(text(batch).contains(java.util.Base64.getEncoder().encodeToString(png)))
        assertTrue(!text(batch).contains(other.toString()), "a course without a cover is left out")
        // Another picture is another file.
        val other2 = ByteArray(3000) { it.toByte() }
        assertEquals(201, author.publish(zip(course(id, answer = "q", cover = "images/other.webp"), mapOf("images/other.webp" to other2))).statusCode())
        assertTrue(coverOf() != name && coverOf().endsWith(".webp"))
    }

    @Test fun aCoverMustBeInTheArchiveAndSmallAndTheBatchHasALimit() {
        val author = Author(); val id = UUID.randomUUID()
        val missing = author.publish(zip(course(id, cover = "images/none.png")))
        assertEquals(422, missing.statusCode()); assertTrue(text(missing).contains("images/none.png"), text(missing))
        val big = author.publish(zip(course(id, cover = "images/big.png"), mapOf("images/big.png" to ByteArray(251 * 1024))))
        assertEquals(422, big.statusCode()); assertTrue(text(big).contains("250 KB"), text(big))
        assertEquals(400, call("GET", "/catalog/covers?ids=" + List(51) { UUID.randomUUID() }.joinToString(",")).statusCode())
        assertEquals(400, call("GET", "/catalog/covers").statusCode())
    }

    @Test fun aFileThatDoesNotReadIsRefusedWithTheListOfProblemsAndNothingIsStored() {
        val author = Author(); val id = UUID.randomUUID()
        val r = author.publish("""{ "id": "$id", "name": "Bad", "topics": [ { "title": "A", "exercises": [ { "type": "nope" } ] } ] }""".toByteArray())
        assertEquals(422, r.statusCode())
        assertTrue(text(r).contains("invalid-course") && text(r).contains("problems"), text(r))
        assertEquals(404, call("GET", "/catalog/courses/$id").statusCode())
        assertEquals(422, author.publish(byteArrayOf(80, 75, 3, 4, 0, 0)).statusCode(), "not a zip")
    }

    @Test fun losingIdsNeedsACodeThatServesOnlyThatFile() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(course(id))
        val smaller = course(id, withB = false)
        val refused = author.publish(smaller)
        assertEquals(409, refused.statusCode())
        assertTrue(text(refused).contains(topicB.toString()) && text(refused).contains(exerciseB.toString()), "the report names what goes: ${text(refused)}")
        val code = field(refused, "code")
        assertEquals(409, author.publish(course(id, withB = false, answer = "other"), code).statusCode(), "the code is for the file it was given for")
        val newCode = field(author.publish(smaller), "code")
        val ok = author.publish(smaller, newCode)
        assertEquals(201, ok.statusCode(), text(ok))
        assertTrue(text(ok).contains(""""version":2"""))
        assertEquals(201, author.publish(course(id)).statusCode(), "the ids come back: no code needed")
        assertEquals(409, author.publish(smaller, newCode).statusCode(), "a code is used once")
    }

    @Test fun anAdminPublishesAndDeletesAnyCourseWhoeverFirstPublishedItButOnlyWithASession() {
        val first = Author(); val other = Author(); val id = UUID.randomUUID()
        first.publish(course(id))
        assertEquals(201, other.publish(course(id, answer = "changed by another admin")).statusCode(), "the owner is only a record")
        assertTrue(text(call("GET", "/catalog/courses/$id")).contains(""""version":2"""))
        assertEquals(401, call("PUT", "/publish", course(id)).statusCode(), "no session")
        assertEquals(401, call("PUT", "/publish", course(id), "not-a-session").statusCode(), "a wrong token")
        val ask = other.delete(id)
        assertEquals(409, ask.statusCode())
        assertEquals(204, other.delete(id, field(ask, "code")).statusCode(), "deleted by an admin who is not the one who first published it")
        assertEquals(404, call("GET", "/catalog/courses/$id").statusCode())
    }

    @Test fun aPersonWithoutTheRightPublishesNothingAndDeletesNothing() {
        val owner = Author(); val reader = Author(admin = false); val id = UUID.randomUUID()
        owner.publish(course(id))
        assertEquals(403, reader.publish(course(UUID.randomUUID())).statusCode(), "a new course")
        assertEquals(403, reader.publish(course(id, answer = "q")).statusCode(), "an existing course")
        assertEquals(403, reader.delete(id).statusCode())
        assertEquals(404, call("GET", "/catalog/courses/${UUID.randomUUID()}").statusCode())
    }

    @Test fun signingOutEverywhereTakesThePublishingAwayToo() {
        val author = Author()
        assertEquals(201, author.publish(course(UUID.randomUUID())).statusCode())
        assertEquals(204, call("DELETE", "/sessions", token = author.token).statusCode())
        assertEquals(401, author.publish(course(UUID.randomUUID())).statusCode())
    }

    @Test fun deletingTakesTheCourseOutOfTheCatalogWithACodeAndPublishingBringsItBack() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(course(id))
        val ask = author.delete(id)
        assertEquals(409, ask.statusCode())
        assertEquals(200, call("GET", "/catalog/courses/$id").statusCode(), "still there")
        assertEquals(204, author.delete(id, field(ask, "code")).statusCode())
        assertEquals(404, call("GET", "/catalog/courses/$id").statusCode())
        assertEquals(404, call("GET", "/catalog/courses/$id/download").statusCode())
        assertTrue(!text(call("GET", "/catalog/courses?limit=200")).contains(id.toString()))
        assertEquals(404, author.delete(id).statusCode())
        val back = author.publish(course(id))
        assertEquals(200, back.statusCode(), "the same content, so no new version")
        assertEquals(200, call("GET", "/catalog/courses/$id").statusCode())
    }

    @Test fun theCatalogListIsPagedByACursor() {
        val author = Author()
        val ids = (1..3).map { UUID.randomUUID().also { id -> author.publish(course(id, "Paged")) } }
        val seen = mutableSetOf<String>()
        var after: String? = null
        do {
            val page = text(call("GET", "/catalog/courses?limit=2" + (after?.let { "&after=$it" } ?: "")))
            seen += Regex(""""id":"([^"]+)"""").findAll(page).map { it.groupValues[1] }
            after = Regex(""""next":"([^"]+)"""").find(page)?.groupValues?.get(1)
        } while (after != null)
        assertTrue(seen.containsAll(ids.map(UUID::toString)))
        assertEquals(400, call("GET", "/catalog/courses?limit=0").statusCode())
    }

    private val newTopic = """{ "title": "Things happening now", "explanation": { "format": "blocks", "blocks": [ { "type": "text", "text": "Use **is + -ing**." } ] },
        "exercises": [ { "type": "gaps", "items": [ { "text": "She {{is reading}}." } ] } ] }"""

    private fun hashOf(id: UUID) = field(call("GET", "/catalog/courses/$id"), "hash")

    private fun addTopic(author: Author, id: UUID, hash: String, unit: UUID? = null, topic: String = newTopic) =
        call("POST", "/publish/$id/topics", """{ ${unit?.let { """"unitId": "$it",""" } ?: ""} "baseHash": "$hash", "topic": $topic }""".toByteArray(), author.token, json = true)

    @Test fun aTopicIsAddedToTheEndOfAFlatCourseAsItsNextVersionKeepingTheFiles() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(zip(course(id, "Flat", picture = "images/a.png"), mapOf("images/a.png" to byteArrayOf(7))))
        val before = hashOf(id)
        val added = addTopic(author, id, before)
        assertEquals(201, added.statusCode(), text(added))
        assertTrue(text(added).contains(""""version":2"""))
        // The hash it answers is the one the catalog then shows, so the client can compare it with the course it gets.
        assertEquals(field(added, "hash"), hashOf(id))
        assertNotEquals(before, hashOf(id))
        val json = String(unzip(call("GET", "/catalog/courses/$id/download").body()).getValue("course.json"))
        assertTrue(json.indexOf("Things happening now") > json.indexOf(topicB.toString()), "at the end, after the old topics")
        assertTrue(json.contains(topicA.toString()) && json.contains(exerciseB.toString()), "the old ids stay")
        assertTrue(json.contains(field(added, "topicId")), "the new topic has its id")
        assertEquals(listOf<Byte>(7), unzip(call("GET", "/catalog/courses/$id/download").body()).getValue("images/a.png").toList(), "the pictures come along")
        assertEquals(200, call("GET", "/catalog/courses/$id/download?version=1").statusCode(), "version 1 is still there")
    }

    @Test fun aCourseWithUnitsNeedsTheUnitAndAWrongOneIsNotFound() {
        val author = Author(); val id = UUID.randomUUID(); val unit = UUID.randomUUID()
        author.publish("""{ "id": "$id", "name": "Units", "units": [ { "id": "$unit", "title": "U", "topics": [ { "title": "A", "exercises": [ { "type": "gaps", "items": [ { "text": "{{x}}" } ] } ] } ] } ] }""".toByteArray())
        val hash = hashOf(id)
        assertEquals(400, addTopic(author, id, hash).statusCode(), "which unit?")
        assertEquals(404, addTopic(author, id, hash, UUID.randomUUID()).statusCode())
        val ok = addTopic(author, id, hash, unit)
        assertEquals(201, ok.statusCode(), text(ok))
        val course = text(call("GET", "/catalog/courses/$id"))
        assertTrue(course.contains("Things happening now"))
    }

    @Test fun aFlatCourseTakesNoUnit() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(course(id))
        assertEquals(400, addTopic(author, id, hashOf(id), UUID.randomUUID()).statusCode())
    }

    @Test fun aCourseThatChangedSinceIsRefusedWithTheCurrentVersion() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(course(id))
        val old = hashOf(id)
        author.publish(course(id, answer = "changed"))
        val refused = addTopic(author, id, old)
        assertEquals(409, refused.statusCode())
        assertTrue(text(refused).contains("version-conflict"))
        assertEquals(hashOf(id), field(refused, "hash"))
        assertTrue(text(refused).contains(""""version":2"""))
    }

    @Test fun anyAdminMayAddATopicAndAUserIsForbidden() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(course(id))
        assertEquals(403, addTopic(Author(admin = false), id, hashOf(id)).statusCode(), "no right to publish")
        assertEquals(201, addTopic(Author(), id, hashOf(id)).statusCode(), "another admin")
        assertEquals(404, addTopic(author, UUID.randomUUID(), "x").statusCode())
        assertEquals(401, call("POST", "/publish/$id/topics", """{"baseHash":"x","topic":$newTopic}""".toByteArray(), null, json = true).statusCode())
    }

    @Test fun aTopicThatCantBeReadIsRefusedAndNothingIsAdded() {
        val author = Author(); val id = UUID.randomUUID()
        author.publish(course(id))
        val hash = hashOf(id)
        val bad = addTopic(author, id, hash, topic = """{ "title": "T", "exercises": [ { "type": "gaps", "items": [ { "text": "no blank" } ] } ] }""")
        assertEquals(422, bad.statusCode(), text(bad))
        assertTrue(text(bad).contains("invalid-topic"))
        assertEquals(400, addTopic(author, id, hash, topic = "[]").statusCode())
        assertEquals(hash, hashOf(id), "still version 1")
    }
}
