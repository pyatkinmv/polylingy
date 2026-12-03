package com.polylingy.server

import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import org.yaml.snakeyaml.Yaml
import java.io.File
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Step 3.6: the contract file against the code, the form of every error, size limits and the audit log. */
@Testcontainers(disabledWithoutDocker = true)
@ExtendWith(OutputCaptureExtension::class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = ["polylingy.auth.dev-login=true", "polylingy.files.dir=build/test-files"])
class HardeningTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:17")
    }

    @LocalServerPort private var port = 0
    @Autowired private lateinit var mappings: RequestMappingHandlerMapping
    private val http = HttpClient.newHttpClient()

    private fun call(method: String, path: String, body: String? = null, token: String? = null, type: String = "application/json"): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI("http://localhost:$port$path")).method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
        if (body != null) b.header("Content-Type", type)
        if (token != null) b.header("Authorization", "Bearer $token")
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun session(): Pair<String, String> {
        val r = call("POST", "/api/v1/auth/dev", """{"email":"${UUID.randomUUID()}@example.com","deviceId":"${UUID.randomUUID()}"}""")
        fun f(n: String) = Regex(""""$n":"([^"]+)"""").find(r.body())!!.groupValues[1]
        return f("sessionToken") to f("sessionId")
    }

    @Test fun everyRouteOfTheCodeIsInTheContractFileAndTheOtherWayRound() {
        val inCode = mappings.handlerMethods.entries
            .filter { it.value.beanType.isAnnotationPresent(RestController::class.java) }
            .flatMap { (info, _) -> info.methodsCondition.methods.flatMap { m -> info.pathPatternsCondition!!.patternValues.map { "$m ${it.removePrefix("/api/v1")}" } } }
            .toSortedSet()
        @Suppress("UNCHECKED_CAST")
        val doc = Yaml().load<Map<String, Any>>(File("../docs/openapi.yaml").readText()) as Map<String, Map<String, Map<String, Any>>>
        val inFile = doc.getValue("paths").flatMap { (path, ops) -> ops.keys.filter { it in setOf("get", "put", "post", "delete") }.map { "${it.uppercase()} $path" } }.toSortedSet()
        assertEquals(inCode, inFile)
        assertTrue(inCode.size >= 20)
    }

    @Test fun everyErrorHasTheSameForm() {
        val (token, _) = session()
        val cases = mapOf(
            "unknown path" to call("GET", "/api/v1/nothing-here", token = token),
            "wrong method" to call("DELETE", "/api/v1/health"),
            "broken body" to call("POST", "/api/v1/auth/dev", "{ not json"),
            "wrong parameter" to call("GET", "/api/v1/catalog/courses?limit=abc"),
            "bad id" to call("GET", "/api/v1/catalog/courses/not-a-uuid"),
            "no session" to call("GET", "/api/v1/sessions"),
        )
        cases.forEach { (why, r) ->
            assertTrue(r.statusCode() in 400..405, "$why: ${r.statusCode()}")
            assertTrue(r.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"), "$why: ${r.headers()}")
            assertTrue(r.body().contains(""""title":""") && r.body().contains(""""status":${r.statusCode()}"""), "$why: ${r.body()}")
            assertFalse(r.body().contains("Exception") || r.body().contains("at com."), "$why leaks insides: ${r.body()}")
        }
    }

    @Test fun aBodyDeclaredTooBigIsTurnedAwayBeforeItIsRead() {
        val (token, _) = session()
        Socket("localhost", port).use { s ->
            val head = "POST /api/v1/sync/events HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer $token\r\nContent-Type: application/json\r\nContent-Length: 20000000\r\nConnection: close\r\n\r\n"
            s.getOutputStream().write(head.toByteArray()); s.getOutputStream().flush()
            val answer = s.getInputStream().bufferedReader().readText()
            assertTrue(answer.startsWith("HTTP/1.1 413"), answer.take(200))
            assertTrue(answer.contains("too-large"))
        }
    }

    @Test fun theAuditLogNamesTheActionsAndNeverTheSecrets(output: CapturedOutput) {
        val (token, sessionId) = session()
        val tokenResponse = call("POST", "/api/v1/tokens", "{}", token)
        val publishToken = Regex(""""token":"([^"]+)"""").find(tokenResponse.body())!!.groupValues[1]
        call("DELETE", "/api/v1/sessions/$sessionId", token = token)
        val log = output.all
        assertTrue(log.contains("audit action=sign-in"), "sign-in is recorded")
        assertTrue(log.contains("audit action=token-created"))
        assertTrue(log.contains("audit action=session-revoked"))
        assertFalse(log.contains(token) || log.contains(publishToken), "no token in the log")
    }
}
