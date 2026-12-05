package com.polylingy.server

import com.polylingy.core.sync.SyncContractTest
import com.polylingy.core.sync.SyncServer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Assumptions
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.ComposeContainer
import org.testcontainers.containers.wait.strategy.Wait
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The whole stack as it is run: `docker-compose.yml` itself, the server in its image from the jar, PostgreSQL beside it, a volume for files
 * (D31, D33). The contract of core (journal, settings, courses of the list, clocks, 30 000 events) runs over HTTP against it, so what
 * Compose gets wrong (settings, ports, health, the image's user) fails here and not on the machine of the author. Skipped without Docker.
 */
class StackSyncContractTest : SyncContractTest() {
    companion object {
        private var stack: ComposeContainer? = null
        private var url = ""

        @BeforeAll @JvmStatic
        fun up() {
            Assumptions.assumeTrue(runCatching { DockerClientFactory.instance().isDockerAvailable }.getOrDefault(false), "Docker is not running")
            val compose = ComposeContainer(File("../docker-compose.yml").absoluteFile)
                .withEnv(mapOf("POLYLINGY_DEV_LOGIN" to "true", "POLYLINGY_PORT" to "0", "POLYLINGY_DB_PORT" to "0"))
                .withBuild(true) // the image of docker-compose.yml is the published one: the test needs the server of this checkout
                .withExposedService("backend", 8080, Wait.forHttp("/api/v1/health").forStatusCode(200).withStartupTimeout(Duration.ofMinutes(4)))
            compose.start()
            stack = compose
            url = "http://${compose.getServiceHost("backend", 8080)}:${compose.getServicePort("backend", 8080)}"
        }

        @AfterAll @JvmStatic
        fun down() { stack?.stop() }
    }

    override fun newServer(): SyncServer {
        val response = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI("$url/api/v1/auth/dev")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""{"email":"${UUID.randomUUID()}@example.com","deviceId":"${UUID.randomUUID()}","deviceName":"stack"}""")).build(),
            HttpResponse.BodyHandlers.ofString(),
        )
        val token = Regex(""""sessionToken":"([^"]+)"""").find(response.body())!!.groupValues[1]
        return HttpSyncServer(url, token)
    }

    override fun serverNow(): Instant = Clock.System.now()
}
