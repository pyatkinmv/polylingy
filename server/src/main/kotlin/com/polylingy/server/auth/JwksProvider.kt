package com.polylingy.server.auth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.math.BigInteger
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.KeyFactory
import java.security.PublicKey
import java.security.spec.RSAPublicKeySpec
import java.time.Clock
import java.time.Duration
import java.util.Base64

/** The public keys a provider signs its tokens with, by key id. */
interface JwksProvider {
    /** The key of [keyId], or null when the provider has no such key (after looking again if the list may be stale). */
    fun key(keyId: String): PublicKey?
}

/** Keys of the standard JWKS document at [url] (Google's by default), kept for an hour and read again when a token names a key that is not there. */
@Component
class HttpJwksProvider(
    @Value("\${polylingy.auth.google.jwks-url:https://www.googleapis.com/oauth2/v3/certs}") private val url: String,
    private val clock: Clock,
) : JwksProvider {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
    private var keys: Map<String, PublicKey> = emptyMap()
    private var loadedAt = 0L

    @Synchronized
    override fun key(keyId: String): PublicKey? {
        val age = clock.millis() - loadedAt
        if (keyId in keys && age < KEEP_MS) return keys[keyId]
        if (age >= RETRY_MS) load()
        return keys[keyId]
    }

    private fun load() {
        loadedAt = clock.millis()
        val response = http.send(HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) return
        keys = Json.parseToJsonElement(response.body()).jsonObject.getValue("keys").jsonArray.map { it.jsonObject }
            .filter { it["kty"]?.jsonPrimitive?.content == "RSA" }
            .associate { k ->
                fun number(name: String) = BigInteger(1, Base64.getUrlDecoder().decode(k.getValue(name).jsonPrimitive.content))
                k.getValue("kid").jsonPrimitive.content to KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(number("n"), number("e")))
            }
    }

    private companion object {
        const val KEEP_MS = 3_600_000L
        /** A token with an unknown key id may not make the server read the list again at once, again and again. */
        const val RETRY_MS = 60_000L
    }
}
