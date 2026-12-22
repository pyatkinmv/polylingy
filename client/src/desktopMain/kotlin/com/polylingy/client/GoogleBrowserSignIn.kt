package com.polylingy.client

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val log = KotlinLogging.logger {}

/**
 * The OAuth client of this app in Google Cloud ("Desktop app" type). Google gives such an app a secret too, but it isn't a secret
 * (it sits in every copy of the app), so it is kept in the same place as the id. Where it is looked for: [find].
 */
class GoogleOAuthConfig(val clientId: String, val clientSecret: String? = null) {
    companion object {
        /**
         * In this order: the system properties `polylingy.google.clientId` and `polylingy.google.clientSecret`, the environment variables
         * `POLYLINGY_GOOGLE_CLIENT_ID` and `POLYLINGY_GOOGLE_CLIENT_SECRET`, the file `google-oauth.json` in [dataDir]
         * (`{ "clientId": "…", "clientSecret": "…" }`), the same file bundled into the app. Null when there is no client id: Google sign-in is then not offered as set up.
         * [env] and [bundled] are parameters so that a test does not depend on what lies on the machine it runs on.
         */
        fun find(
            dataDir: Path,
            env: (String) -> String? = System::getenv,
            bundled: () -> String? = { GoogleOAuthConfig::class.java.getResourceAsStream("/google-oauth.json")?.use { it.readBytes().decodeToString() } },
        ): GoogleOAuthConfig? {
            fun nonBlank(s: String?) = s?.trim()?.takeIf { it.isNotEmpty() }
            nonBlank(System.getProperty("polylingy.google.clientId"))?.let { return GoogleOAuthConfig(it, nonBlank(System.getProperty("polylingy.google.clientSecret"))) }
            nonBlank(env("POLYLINGY_GOOGLE_CLIENT_ID"))?.let { return GoogleOAuthConfig(it, nonBlank(env("POLYLINGY_GOOGLE_CLIENT_SECRET"))) }
            val file = dataDir.resolve("google-oauth.json")
            if (Files.isRegularFile(file)) return fromJson(Files.readString(file), file.toString())
            // Last, a copy that was put into the app itself when it was built (client/src/desktopMain/resources/google-oauth.json).
            val bundledText = bundled() ?: return null
            return fromJson(bundledText, "the bundled google-oauth.json")
        }

        private fun fromJson(text: String, where: String): GoogleOAuthConfig? = try {
            val json = Json.parseToJsonElement(text).jsonObject
            fun value(key: String) = (json[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
            value("clientId")?.let { GoogleOAuthConfig(it, value("clientSecret")) }
        } catch (e: Exception) {
            log.warn(e) { "$where can't be read" }
            null
        }
    }
}

/**
 * Google's sign-in for a desktop app (RFC 8252, with PKCE): the system browser opens Google's page, Google sends the browser back to a
 * short-lived server on this computer's loopback address with a code, and the code is exchanged for the ID token. Nothing of the person's
 * Google account is kept here; the token goes to our own server, which checks it (D35).
 *
 * [openBrowser] opens an address in the person's browser; the URLs are parameters only so that tests can stand in for Google.
 * [idToken] blocks until the person is done, [timeout] passes, or the thread is interrupted (the person cancelled).
 */
class GoogleBrowserSignIn(
    private val config: GoogleOAuthConfig,
    private val openBrowser: (String) -> Unit,
    private val authUrl: String = "https://accounts.google.com/o/oauth2/v2/auth",
    private val tokenUrl: String = "https://oauth2.googleapis.com/token",
    private val timeout: Duration = 5.minutes,
    private val random: SecureRandom = SecureRandom(),
) : GoogleSignIn {
    override fun idToken(): String {
        val verifier = randomText(48)
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII)))
        val state = randomText(24)
        val nonce = randomText(24)
        val answer = CompletableFuture<Map<String, String>>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { ex -> handle(ex, answer) }
        server.start()
        try {
            val redirect = "http://127.0.0.1:${server.address.port}"
            val url = authUrl + "?" + form(
                "client_id" to config.clientId, "redirect_uri" to redirect, "response_type" to "code", "scope" to "openid email",
                "code_challenge" to challenge, "code_challenge_method" to "S256", "state" to state, "nonce" to nonce, "prompt" to "select_account",
            )
            log.info { "Google sign-in: opening the browser (redirect back to $redirect)" }
            openBrowser(url)
            val params = try {
                answer.get(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            } catch (e: TimeoutException) {
                throw AccountException(false, "Google didn't answer in time. Try again.")
            } catch (e: ExecutionException) {
                throw AccountException(false, e.cause?.message ?: "Google sign-in failed")
            }
            if (params["state"] != state) throw AccountException(false, "The answer didn't match this sign-in. Try again.")
            params["error"]?.let { throw AccountException(false, if (it == "access_denied") "Sign-in was cancelled." else "Google refused: $it") }
            val code = params["code"] ?: throw AccountException(false, "Google sent no code. Try again.")
            val token = exchange(code, verifier, redirect)
            if (claim(token, "nonce") != nonce) throw AccountException(false, "The answer didn't match this sign-in. Try again.")
            return token
        } finally {
            server.stop(0)
        }
    }

    /** The browser's one visit: takes what Google sent in the address; any other path (the tab's icon) is ignored. */
    private fun handle(ex: HttpExchange, answer: CompletableFuture<Map<String, String>>) {
        val params = parse(ex.requestURI.rawQuery)
        val relevant = ex.requestURI.path == "/" && ("state" in params || "error" in params)
        val body = (if (relevant) PAGE else "").toByteArray()
        ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        ex.sendResponseHeaders(if (relevant) 200 else 404, if (body.isEmpty()) -1 else body.size.toLong())
        if (body.isNotEmpty()) ex.responseBody.use { it.write(body) }
        ex.close()
        if (relevant) answer.complete(params)
    }

    private fun exchange(code: String, verifier: String, redirect: String): String {
        val body = form(
            "code" to code, "client_id" to config.clientId, "redirect_uri" to redirect, "grant_type" to "authorization_code", "code_verifier" to verifier,
            *(config.clientSecret?.let { arrayOf("client_secret" to it) } ?: emptyArray()),
        )
        val request = HttpRequest.newBuilder(URI(tokenUrl)).timeout(java.time.Duration.ofSeconds(30))
            .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body)).build()
        val response = try {
            HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            throw AccountException(true, "Can't reach Google: ${e.message ?: e::class.simpleName}")
        }
        val json = runCatching { Json.parseToJsonElement(response.body()).jsonObject }.getOrNull()
        val token = (json?.get("id_token") as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (response.statusCode() >= 400 || token == null) {
            log.warn { "Google's token answer: ${response.statusCode()} ${response.body().take(300)}" }
            throw AccountException(false, "Google didn't give a sign-in token (${(json?.get("error") as? JsonPrimitive)?.content ?: "HTTP ${response.statusCode()}"}).")
        }
        return token
    }

    private fun claim(token: String, name: String): String? = runCatching {
        val payload = String(Base64.getUrlDecoder().decode(token.split('.')[1]), StandardCharsets.UTF_8)
        ((Json.parseToJsonElement(payload) as JsonObject)[name] as? JsonPrimitive)?.content
    }.getOrNull()

    private fun randomText(bytes: Int) = base64Url(ByteArray(bytes).also(random::nextBytes))

    private fun base64Url(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun form(vararg pairs: Pair<String, String>) = pairs.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

    private fun enc(s: String) = URLEncoder.encode(s, StandardCharsets.UTF_8)

    private fun parse(query: String?): Map<String, String> = query.orEmpty().split('&').filter { it.contains('=') }
        .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), StandardCharsets.UTF_8) }

    private companion object {
        const val PAGE = "<!doctype html><meta charset=\"utf-8\"><title>Polylingy</title>" +
            "<body style=\"font-family:sans-serif;text-align:center;margin-top:20vh\"><h2>You can close this tab</h2><p>Return to Polylingy to continue.</p></body>"
    }
}
