package com.polylingy.server

import com.polylingy.core.sync.PublishedCourse
import com.polylingy.core.sync.SyncCatalogContractTest
import com.polylingy.core.sync.SyncServer
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.jdbc.core.simple.JdbcClient
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The part of the contract that needs a course in the catalog, against the real server. A course gets there as the server's own rows: the
 * exact version and stamp a scenario wants can't be had by publishing (the server numbers and stamps itself, see [CatalogApiTest]).
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["polylingy.auth.dev-login=true"])
class HttpSyncCatalogContractTest : SyncCatalogContractTest() {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:16")
    }

    @LocalServerPort private var port = 0
    @Autowired private lateinit var db: JdbcClient

    override fun newServer(): SyncServer {
        val base = "http://localhost:$port"
        val response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI("$base/api/v1/auth/dev")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""{"email":"${UUID.randomUUID()}@example.com","deviceId":"${UUID.randomUUID()}","deviceName":"contract"}""")).build(),
            HttpResponse.BodyHandlers.ofString(),
        )
        val token = Regex(""""sessionToken":"([^"]+)"""").find(response.body())!!.groupValues[1]
        return HttpSyncServer(base, token)
    }

    override fun serverNow(): Instant = Clock.System.now()

    override fun publish(course: PublishedCourse) {
        val owner = UUID.randomUUID()
        db.sql("INSERT INTO users(id) VALUES (:id)").param("id", owner).update()
        db.sql("INSERT INTO courses(id, slug, name, owner_user_id) VALUES (:id, :s, 'c', :o)").param("id", UUID.fromString(course.id.toString())).param("s", "c_${course.id}").param("o", owner).update()
        db.sql("INSERT INTO course_versions(course_id, version, hash, min_app_version, body) VALUES (:id, :v, :h, :m, :b)")
            .param("id", UUID.fromString(course.id.toString())).param("v", course.version).param("h", course.hash).param("m", course.minAppVersion.toString()).param("b", course.json).update()
    }
}
