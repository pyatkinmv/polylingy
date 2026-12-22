package com.polylingy.client

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Google's sign-in of the desktop app against a stand-in for Google: the browser, the page and the token address. */
class GoogleBrowserSignInTest {
    private val tokenCalls = mutableListOf<Map<String, String>>()
    private var tokenAnswer: (Map<String, String>, String) -> Pair<Int, String> = { _, nonce -> 200 to """{"id_token":"${idToken(nonce, "ana@gmail.com")}"}""" }
    private var lastNonce = ""

    private val google = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/token") { ex ->
            val form = parse(ex.requestBody.readBytes().decodeToString())
            tokenCalls += form
            val (status, body) = tokenAnswer(form, lastNonce)
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
            ex.close()
        }
        start()
    }
    private val tokenUrl = "http://127.0.0.1:${google.address.port}/token"

    @AfterTest fun stop() = google.stop(0)

    private fun parse(s: String) = s.split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    private fun idToken(nonce: String, email: String): String {
        fun part(json: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())
        return part("""{"alg":"RS256"}""") + "." + part("""{"email":"$email","nonce":"$nonce"}""") + ".sig"
    }

    /** The person in the browser: what Google's page would do once they pick an account, then redirect back with [reply]. */
    private fun browser(reply: (query: Map<String, String>) -> String): (String) -> Unit = { url ->
        val query = parse(url.substringAfter('?'))
        lastNonce = query.getValue("nonce")
        thread {
            val back = query.getValue("redirect_uri") + "/?" + reply(query)
            HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI(back)).build(), HttpResponse.BodyHandlers.ofString())
        }
    }

    private fun signIn(open: (String) -> Unit, timeout: kotlin.time.Duration = 10.seconds) =
        GoogleBrowserSignIn(GoogleOAuthConfig("client-1", "secret-1"), open, authUrl = "https://google.test/auth", tokenUrl = tokenUrl, timeout = timeout)

    @Test fun theCodeIsExchangedForTheTokenWithTheProofOfTheChallenge() {
        var asked: Map<String, String> = emptyMap()
        val token = signIn(browser { q -> asked = q; "code=the-code&state=${q.getValue("state")}" }).idToken()
        assertEquals("ana@gmail.com", idTokenEmail(token))
        assertEquals("client-1", asked["client_id"])
        assertEquals("openid email", asked["scope"])
        assertEquals("S256", asked["code_challenge_method"])
        assertTrue(asked.getValue("redirect_uri").startsWith("http://127.0.0.1:"))
        val call = tokenCalls.single()
        assertEquals("the-code", call["code"])
        assertEquals("secret-1", call["client_secret"])
        assertEquals(asked["redirect_uri"], call["redirect_uri"])
        val proof = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(call.getValue("code_verifier").toByteArray()))
        assertEquals(asked["code_challenge"], proof, "the verifier is the one the challenge was made of")
    }

    @Test fun anAnswerForAnotherSignInIsRefused() {
        val e = assertFailsWith<AccountException> { signIn(browser { "code=c&state=another" }).idToken() }
        assertContains(e.message!!, "didn't match")
        assertTrue(tokenCalls.isEmpty(), "no code is exchanged")
    }

    @Test fun thePersonSayingNoIsToldItWasCancelled() {
        val e = assertFailsWith<AccountException> { signIn(browser { q -> "error=access_denied&state=${q.getValue("state")}" }).idToken() }
        assertEquals("Sign-in was cancelled.", e.message)
    }

    @Test fun aTokenForAnotherNonceIsRefused() {
        tokenAnswer = { _, _ -> 200 to """{"id_token":"${idToken("other", "ana@gmail.com")}"}""" }
        assertFailsWith<AccountException> { signIn(browser { q -> "code=c&state=${q.getValue("state")}" }).idToken() }
    }

    @Test fun googleRefusingTheCodeIsReported() {
        tokenAnswer = { _, _ -> 400 to """{"error":"invalid_grant"}""" }
        val e = assertFailsWith<AccountException> { signIn(browser { q -> "code=c&state=${q.getValue("state")}" }).idToken() }
        assertContains(e.message!!, "invalid_grant")
    }

    @Test fun noAnswerInTimeEndsTheWait() {
        val e = assertFailsWith<AccountException> { signIn({}, timeout = 300.milliseconds).idToken() }
        assertContains(e.message!!, "in time")
    }

    @Test fun cancellingInterruptsTheWaitAndFreesThePort() {
        var failure: Throwable? = null
        val worker = thread { try { signIn({}).idToken() } catch (e: Throwable) { failure = e } }
        Thread.sleep(300)
        worker.interrupt()
        worker.join(5_000)
        assertTrue(failure is InterruptedException || failure?.cause is InterruptedException, "was $failure")
    }

    @Test fun aVisitOfTheTabsIconDoesNotEndTheSignIn() {
        val token = signIn(open = { url ->
            val q = parse(url.substringAfter('?'))
            lastNonce = q.getValue("nonce")
            thread {
                val base = q.getValue("redirect_uri")
                HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI("$base/favicon.ico")).build(), HttpResponse.BodyHandlers.ofString())
                HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI("$base/?code=c&state=${q.getValue("state")}")).build(), HttpResponse.BodyHandlers.ofString())
            }
        }).idToken()
        assertEquals("ana@gmail.com", idTokenEmail(token))
    }

    @Test fun theClientIsFoundInTheFileOfTheDataFolderAndSystemPropertiesWin() {
        val dir = Files.createTempDirectory("polylingy-google")
        try {
            assertNull(GoogleOAuthConfig.find(dir, env = { null }, bundled = { null }))
            Files.writeString(dir.resolve("google-oauth.json"), """{ "clientId": "from-file", "clientSecret": "s" }""")
            assertEquals("from-file", GoogleOAuthConfig.find(dir, env = { null }, bundled = { null })!!.clientId)
            System.setProperty("polylingy.google.clientId", "from-property")
            assertEquals("from-property", GoogleOAuthConfig.find(dir, env = { null }, bundled = { null })!!.clientId)
            System.clearProperty("polylingy.google.clientId")
            Files.writeString(dir.resolve("google-oauth.json"), "not json")
            assertNull(GoogleOAuthConfig.find(dir, env = { null }, bundled = { null }))
        } finally {
            System.clearProperty("polylingy.google.clientId")
            dir.toFile().deleteRecursively()
        }
    }
}
