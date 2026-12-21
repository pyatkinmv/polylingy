package com.polylingy.server.auth

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression
import org.springframework.stereotype.Component
import java.security.Signature
import java.time.Clock
import java.util.Base64

/**
 * Sign-in with Google (D35): the app gets an ID token from Google and brings it here; this checks the signature against Google's keys
 * and that the token is for this app (`aud`), from Google (`iss`) and alive (`exp`), and says who it is. On only where
 * `polylingy.auth.google.client-id` is set. It may name several clients, separated by commas: the desktop app, the Android app and the iOS app
 * each have their own client in Google Cloud, and a token is for the client that asked for it.
 */
@Component
@ConditionalOnExpression("!'\${polylingy.auth.google.client-id:}'.isEmpty()")
class GoogleIdentityProvider(
    @Value("\${polylingy.auth.google.client-id}") clientIds: String,
    private val keys: JwksProvider,
    private val clock: Clock,
) : IdentityProvider {
    override val name = "google"

    private val clientIds: Set<String> = clientIds.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    override fun verify(idToken: String): Identity {
        val parts = idToken.split('.')
        if (parts.size != 3) throw InvalidIdentityToken("not a token")
        val header = obj(parts[0]); val claims = obj(parts[1])
        if (text(header, "alg") != "RS256") throw InvalidIdentityToken("only RS256 is accepted")
        val key = keys.key(text(header, "kid") ?: throw InvalidIdentityToken("no key id")) ?: throw InvalidIdentityToken("unknown key")
        val signed = try {
            Signature.getInstance("SHA256withRSA").run {
                initVerify(key)
                update("${parts[0]}.${parts[1]}".toByteArray())
                verify(Base64.getUrlDecoder().decode(parts[2]))
            }
        } catch (e: Exception) {
            false
        }
        if (!signed) throw InvalidIdentityToken("bad signature")
        if (text(claims, "iss") !in ISSUERS) throw InvalidIdentityToken("not issued by Google")
        val audience = claims["aud"]
        val audiences = if (audience is JsonArray) audience.map { it.jsonPrimitive.content } else listOfNotNull(text(claims, "aud"))
        if (audiences.none { it in clientIds }) throw InvalidIdentityToken("not for this app")
        val now = clock.millis() / 1000
        val expires = claims["exp"]?.jsonPrimitive?.longOrNull ?: throw InvalidIdentityToken("no expiry")
        if (expires + LEEWAY_SECONDS < now) throw InvalidIdentityToken("expired")
        claims["nbf"]?.jsonPrimitive?.longOrNull?.let { if (it - LEEWAY_SECONDS > now) throw InvalidIdentityToken("not valid yet") }
        return Identity(name, text(claims, "sub") ?: throw InvalidIdentityToken("no subject"), text(claims, "email"))
    }

    private fun text(o: JsonObject, name: String) = o[name]?.jsonPrimitive?.takeIf { it.isString }?.content

    private fun obj(part: String): JsonObject = try {
        Json.parseToJsonElement(String(Base64.getUrlDecoder().decode(part))).jsonObject
    } catch (e: Exception) {
        throw InvalidIdentityToken("not a token")
    }

    private companion object {
        val ISSUERS = setOf("https://accounts.google.com", "accounts.google.com")
        const val LEEWAY_SECONDS = 60
    }
}
