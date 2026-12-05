package com.polylingy.server

import com.polylingy.core.sync.SyncContractTest
import com.polylingy.core.sync.SyncServer
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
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

/** The contract of core (journal, settings, "my courses", clock, protocol) against the real server and a real PostgreSQL. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["polylingy.auth.dev-login=true"])
class HttpSyncContractTest : SyncContractTest() {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:16")
    }

    @LocalServerPort private var port = 0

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
}
