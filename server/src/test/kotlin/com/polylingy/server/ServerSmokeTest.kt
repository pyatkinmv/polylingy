package com.polylingy.server

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The server against a real PostgreSQL (skipped when Docker isn't running): health, signing in, sessions, the open and the closed paths. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["polylingy.auth.dev-login=true"])
class ServerSmokeTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:16")
    }

    @LocalServerPort private var port = 0
    private val http = HttpClient.newHttpClient()

    private fun call(method: String, path: String, body: String? = null, token: String? = null): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI("http://localhost:$port/api/v1$path"))
            .method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
        if (body != null) builder.header("Content-Type", "application/json")
        if (token != null) builder.header("Authorization", "Bearer $token")
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun signIn(email: String, device: UUID = UUID.randomUUID()): String {
        val response = call("POST", "/auth/dev", """{"email":"$email","deviceId":"$device","deviceName":"test"}""")
        assertEquals(200, response.statusCode(), response.body())
        return Regex(""""sessionToken":"([^"]+)"""").find(response.body())!!.groupValues[1]
    }

    @Test fun thePublicPagesOfTheConsentScreenAreOpenAndLinkToEachOther() {
        fun page(path: String) = http.send(HttpRequest.newBuilder(URI("http://localhost:$port$path")).GET().build(), HttpResponse.BodyHandlers.ofString())
        val home = page("/")
        assertEquals(200, home.statusCode()); assertTrue(home.body().contains("href=\"/privacy\""), "the home page links to the privacy policy")
        assertEquals(200, page("/privacy").statusCode()); assertTrue(page("/privacy").body().contains("Privacy policy"))
        assertEquals(200, page("/terms").statusCode()); assertTrue(page("/terms").body().contains("<h1>Terms</h1>"))
        for (icon in listOf("/logo.svg", "/favicon.ico", "/apple-touch-icon.png")) assertEquals(200, page(icon).statusCode(), icon)
        assertEquals(404, page("/nothing-here").statusCode())
    }

    @Test fun healthIsOpenAndSaysTheVersionAndProtocol() {
        val response = call("GET", "/health")
        assertEquals(200, response.statusCode())
        assertTrue("\"status\":\"ok\"" in response.body() && "\"syncProtocol\":1" in response.body(), response.body())
    }

    @Test fun aProtectedPathNeedsASession() {
        assertEquals(401, call("GET", "/sessions").statusCode())
        assertEquals(401, call("GET", "/sessions", token = "nonsense").statusCode())
        val denied = call("GET", "/sessions")
        assertTrue(denied.headers().firstValue("Content-Type").get().startsWith("application/problem+json"))
    }

    @Test fun aSessionListsTheDevicesOfItsOwnerOnly() {
        val mine = signIn("a@example.com")
        signIn("a@example.com")                                 // a second device of the same person
        val other = signIn("b@example.com")
        val list = call("GET", "/sessions", token = mine).body()
        assertEquals(2, Regex(""""deviceName"""").findAll(list).count(), list)
        assertEquals(1, Regex(""""current":true""").findAll(list).count(), list)
        assertEquals(1, Regex(""""deviceName"""").findAll(call("GET", "/sessions", token = other).body()).count())
    }

    @Test fun theSameEmailIsTheSamePerson() {
        fun userId(email: String) = Regex(""""userId":"([^"]+)"""").find(call("POST", "/auth/dev", """{"email":"$email","deviceId":"${UUID.randomUUID()}"}""").body())!!.groupValues[1]
        assertEquals(userId("same@example.com"), userId("SAME@example.com "))
        assertTrue(userId("one@example.com") != userId("two@example.com"))
    }

    @Test fun devLoginIsOffByDefault() {
        // The properties of this test class turn it on; the default is checked on the controller's own default value.
        assertEquals("false", AuthDefaults.devLogin)
    }
}

private object AuthDefaults {
    val devLogin: String = Regex("""dev-login: \$\{POLYLINGY_DEV_LOGIN:(\w+)}""").find(
        java.io.File("src/main/resources/application.yml").readText(),
    )!!.groupValues[1]
}
