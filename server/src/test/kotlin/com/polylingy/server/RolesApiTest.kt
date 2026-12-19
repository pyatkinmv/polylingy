package com.polylingy.server

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.simple.JdbcClient
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

/** A right is a key of the role's JSON (D44): only `true` grants, anything else (missing, false, not a boolean) does not, and each right is its own. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["polylingy.auth.dev-login=true", "polylingy.files.dir=build/test-files-roles"])
class RolesApiTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:16")
    }

    @LocalServerPort private var port = 0
    @Autowired private lateinit var db: JdbcClient
    private val http = HttpClient.newHttpClient()

    private fun call(method: String, path: String, token: String? = null, body: ByteArray? = null, json: Boolean = false): Int {
        val b = HttpRequest.newBuilder(URI("http://localhost:$port/api/v1$path")).method(method, body?.let(HttpRequest.BodyPublishers::ofByteArray) ?: HttpRequest.BodyPublishers.noBody())
        if (json) b.header("Content-Type", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return http.send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString()).statusCode()
    }

    private fun tokenOf(role: String): String {
        val r = http.send(
            HttpRequest.newBuilder(URI("http://localhost:$port/api/v1/auth/dev")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""{"email":"${UUID.randomUUID()}@example.com","deviceId":"${UUID.randomUUID()}","role":"$role"}""")).build(),
            java.net.http.HttpResponse.BodyHandlers.ofString(),
        ).body()
        return Regex(""""sessionToken":"([^"]+)"""").find(r)!!.groupValues[1]
    }

    private fun role(name: String, permissions: String) {
        db.sql("INSERT INTO roles(name, permissions) VALUES (:n, CAST(:p AS jsonb)) ON CONFLICT (name) DO UPDATE SET permissions = CAST(:p AS jsonb)").param("n", name).param("p", permissions).update()
    }

    private fun zip(id: UUID): ByteArray {
        val json = """{ "id": "$id", "name": "Roles", "topics": [ { "id": "${UUID.randomUUID()}", "title": "A", "exercises": [ { "id": "${UUID.randomUUID()}", "type": "gaps", "items": [ { "text": "{{x}}" } ] } ] } ] }"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry("course.json")); z.write(json.toByteArray()); z.closeEntry() }
        return out.toByteArray()
    }

    @Test fun theRolesOfTheMigrationAreUserWithNothingAndAdminWithEverything() {
        assertEquals("{}", db.sql("SELECT permissions::text FROM roles WHERE name = 'user'").query(String::class.java).single())
        val admin = db.sql("SELECT permissions FROM roles WHERE name = 'admin'").query(String::class.java).single()
        assertEquals(true, """"publish": true""" in admin && """"ai": true""" in admin, admin)
        assertEquals("user", db.sql("SELECT column_default FROM information_schema.columns WHERE table_name = 'users' AND column_name = 'role'").query(String::class.java).single().substringAfter("'").substringBefore("'"))
    }

    @Test fun aRoleHoldsOnlyTheRightsWhoseKeyIsTrue() {
        role("only-publish", """{"publish": true}""")
        role("only-ai", """{"ai": true}""")
        role("false-and-text", """{"publish": false, "ai": "yes"}""")
        val publishOnly = tokenOf("only-publish"); val aiOnly = tokenOf("only-ai"); val none = tokenOf("false-and-text")

        assertEquals(201, call("PUT", "/publish", publishOnly, zip(UUID.randomUUID())))
        assertEquals(403, call("PUT", "/publish", aiOnly, zip(UUID.randomUUID())))
        assertEquals(403, call("PUT", "/publish", none, zip(UUID.randomUUID())))

        assertEquals(403, call("GET", "/ai/presets", publishOnly))
        assertEquals(200, call("GET", "/ai/presets", aiOnly))
        assertEquals(403, call("GET", "/ai/presets", none))
    }
}
