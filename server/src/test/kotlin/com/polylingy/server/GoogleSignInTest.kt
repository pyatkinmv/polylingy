package com.polylingy.server

import com.polylingy.server.auth.JwksProvider
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.Signature
import java.time.Instant
import java.util.Base64
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val CLIENT_ID = "polylingy-test-client.apps.googleusercontent.com"
private const val ANDROID_CLIENT_ID = "polylingy-test-android.apps.googleusercontent.com"

private fun newKeys(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

/** Google's key list replaced by one of our own: tokens are signed here, nothing goes to the real Google. */
@TestConfiguration
class StubJwks {
    companion object {
        val google = newKeys()
        val stranger = newKeys()
    }

    @Bean @Primary
    fun jwks() = object : JwksProvider {
        override fun key(keyId: String): PublicKey? = if (keyId == "k1") google.public else null
    }
}

/** Signing in with a Google ID token, and what a person can do with their sessions (D25, D35); the keys are a stub, the rest is the real server. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["polylingy.auth.google.client-id=$CLIENT_ID, $ANDROID_CLIENT_ID"],
)
@Import(StubJwks::class)
class GoogleSignInTest {
    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:16")
    }

    @LocalServerPort private var port = 0
    private val http = HttpClient.newHttpClient()

    private fun call(method: String, path: String, body: String? = null, token: String? = null): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI("http://localhost:$port/api/v1$path")).method(method, body?.let(HttpRequest.BodyPublishers::ofString) ?: HttpRequest.BodyPublishers.noBody())
        if (body != null) b.header("Content-Type", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun idToken(
        subject: String = "sub-${UUID.randomUUID()}", audience: String = CLIENT_ID, issuer: String = "https://accounts.google.com",
        expiresIn: Long = 3600, keyId: String = "k1", alg: String = "RS256", signWith: KeyPair = StubJwks.google, email: String = "reader@example.com",
    ): String {
        val header = b64("""{"alg":"$alg","kid":"$keyId","typ":"JWT"}""".toByteArray())
        val claims = b64("""{"iss":"$issuer","aud":"$audience","sub":"$subject","email":"$email","exp":${Instant.now().epochSecond + expiresIn}}""".toByteArray())
        val signature = Signature.getInstance("SHA256withRSA").run { initSign(signWith.private); update("$header.$claims".toByteArray()); sign() }
        return "$header.$claims.${b64(signature)}"
    }

    private fun signIn(token: String, device: UUID = UUID.randomUUID()) =
        call("POST", "/auth/google", """{"idToken":"$token","deviceId":"$device","deviceName":"test"}""")

    private fun field(r: HttpResponse<String>, name: String) = Regex(""""$name":"([^"]+)"""").find(r.body())!!.groupValues[1]

    private fun hello(session: String) = http.send(
        HttpRequest.newBuilder(URI("http://localhost:$port/api/v1/sync/hello")).header("Authorization", "Bearer $session")
            .header("X-Polylingy-Protocol", "1").header("X-Client-Time", Instant.now().toString()).build(),
        HttpResponse.BodyHandlers.ofString(),
    ).statusCode()

    @Test fun aGoodTokenGivesASessionOfTheServersOwn() {
        val r = signIn(idToken())
        assertEquals(200, r.statusCode(), r.body())
        assertEquals(200, hello(field(r, "sessionToken")))
    }

    @Test fun aTokenForAnyOfTheClientsOfTheAppIsAccepted() {
        assertEquals(200, signIn(idToken(audience = ANDROID_CLIENT_ID)).statusCode())
        assertEquals(200, signIn(idToken(audience = CLIENT_ID)).statusCode())
    }

    @Test fun theSamePersonOnTwoDevicesIsOneUserWithTwoSessions() {
        val subject = "sub-${UUID.randomUUID()}"
        val laptop = signIn(idToken(subject)); val phone = signIn(idToken(subject))
        assertEquals(field(laptop, "userId"), field(phone, "userId"))
        val list = call("GET", "/sessions", token = field(laptop, "sessionToken")).body()
        assertEquals(2, Regex(""""deviceName"""").findAll(list).count())
        assertNotEqualsUser(subject)
    }

    private fun assertNotEqualsUser(subject: String) {
        assertTrue(field(signIn(idToken("another-$subject")), "userId") != field(signIn(idToken(subject)), "userId"), "another subject is another person")
    }

    @Test fun tokensThatAreNotGoodAreRefused() {
        val bad = mapOf(
            "signed by someone else" to idToken(signWith = StubJwks.stranger),
            "for another app" to idToken(audience = "someone-else.apps.googleusercontent.com"),
            "not from Google" to idToken(issuer = "https://evil.example.com"),
            "expired" to idToken(expiresIn = -3600),
            "unknown key" to idToken(keyId = "k2"),
            "no signature algorithm" to "${b64("""{"alg":"none","kid":"k1"}""".toByteArray())}.${b64("""{"iss":"https://accounts.google.com","aud":"$CLIENT_ID","sub":"x","exp":9999999999}""".toByteArray())}.",
            "not a token" to "hello",
        )
        bad.forEach { (why, token) ->
            val r = signIn(token)
            assertEquals(401, r.statusCode(), "$why: ${r.body()}")
            assertTrue(r.body().contains("invalid-token"), why)
        }
        assertEquals(404, call("POST", "/auth/facebook", """{"idToken":"x","deviceId":"${UUID.randomUUID()}"}""").statusCode())
    }

    @Test fun aRevokedSessionIsRefusedAtOnceAndOthersKeepWorking() {
        val subject = "sub-${UUID.randomUUID()}"
        val laptop = signIn(idToken(subject)); val phone = signIn(idToken(subject))
        val laptopToken = field(laptop, "sessionToken"); val phoneToken = field(phone, "sessionToken")
        assertEquals(204, call("DELETE", "/sessions/${field(phone, "sessionId")}", token = laptopToken).statusCode())
        assertEquals(401, hello(phoneToken), "the lost phone is out")
        assertEquals(200, hello(laptopToken))
        assertEquals(404, call("DELETE", "/sessions/${field(phone, "sessionId")}", token = laptopToken).statusCode(), "already gone")
    }

    @Test fun signingOutEverywhereEndsEverySessionOfThePersonOnly() {
        val subject = "sub-${UUID.randomUUID()}"
        val a = field(signIn(idToken(subject)), "sessionToken"); val b = field(signIn(idToken(subject)), "sessionToken")
        val other = signIn(idToken())
        assertEquals(204, call("DELETE", "/sessions", token = a).statusCode())
        assertEquals(401, hello(a)); assertEquals(401, hello(b))
        assertEquals(200, hello(field(other, "sessionToken")))
    }

    @Test fun nobodyEndsTheSessionOfSomeoneElse() {
        val mine = field(signIn(idToken()), "sessionToken")
        val theirs = signIn(idToken())
        assertEquals(404, call("DELETE", "/sessions/${field(theirs, "sessionId")}", token = mine).statusCode())
        assertEquals(200, hello(field(theirs, "sessionToken")))
    }
}
