package com.polylingy.server.auth

/** Who a provider says a person is: [subject] is the provider's own stable id for them, never the email (D20). */
data class Identity(val provider: String, val subject: String, val email: String?)

/** The token is not acceptable: bad signature, wrong audience or issuer, expired, or not a token at all. */
class InvalidIdentityToken(message: String) : RuntimeException(message)

/** A way of signing in (D20): checks what the client brought and says who it is. Google is the first; another is a new class, nothing else changes. */
interface IdentityProvider {
    /** The name in the path (`/auth/<name>`) and in `user_identities.provider`. */
    val name: String

    fun verify(idToken: String): Identity
}
