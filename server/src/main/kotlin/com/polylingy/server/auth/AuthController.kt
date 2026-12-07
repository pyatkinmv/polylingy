package com.polylingy.server.auth

import com.polylingy.server.auth.api.currentUser
import com.polylingy.server.web.ApiException
import com.polylingy.server.web.Audit
import jakarta.servlet.http.HttpServletRequest
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

data class DevLoginRequest(val email: String, val deviceId: UUID, val deviceName: String = "device", val publisher: Boolean = false, val ai: Boolean = false)
data class IdTokenRequest(val idToken: String, val deviceId: UUID, val deviceName: String = "device")
data class SessionResponse(val userId: UUID, val sessionId: UUID, val sessionToken: String)
data class SessionItem(val id: UUID, val deviceId: UUID, val deviceName: String, val createdAt: Instant, val lastUsedAt: Instant, val current: Boolean)

@RestController
@RequestMapping("/api/v1")
class AuthController(
    private val sessions: SessionService,
    providers: List<IdentityProvider>,
    @Value("\${polylingy.auth.dev-login:false}") private val devLogin: Boolean,
) {
    /** Sign-in without Google, only where the server is started for development or tests (`polylingy.auth.dev-login=true`). */
    @PostMapping("/auth/dev")
    fun dev(@RequestBody body: DevLoginRequest): SessionResponse {
        if (!devLogin) throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such path")
        val s = sessions.signIn("dev", body.email.trim().lowercase(), body.email.trim(), body.deviceId, body.deviceName)
        if (body.publisher) sessions.allowPublishing(s.userId)
        if (body.ai) sessions.allowAi(s.userId)
        Audit.record("sign-in", s.userId, "provider" to "dev", "session" to s.sessionId)
        return SessionResponse(s.userId, s.sessionId, s.token)
    }

    private val providers = providers.associateBy { it.name }

    /** Signing in with a provider's token (D35): [idToken] is what Google gave the app; the session is the server's own. */
    @PostMapping("/auth/{provider}")
    fun signIn(@PathVariable provider: String, @RequestBody body: IdTokenRequest): SessionResponse {
        val p = providers[provider] ?: throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such way of signing in: $provider")
        val identity = try {
            p.verify(body.idToken)
        } catch (e: InvalidIdentityToken) {
            throw ApiException(HttpStatus.UNAUTHORIZED, "invalid-token", "The sign-in token is not accepted: ${e.message}")
        }
        val s = sessions.signIn(identity.provider, identity.subject, identity.email, body.deviceId, body.deviceName)
        Audit.record("sign-in", s.userId, "provider" to identity.provider, "session" to s.sessionId)
        return SessionResponse(s.userId, s.sessionId, s.token)
    }

    /** Ends one of the person's sessions: another device lost, or this one signing out. */
    @DeleteMapping("/sessions/{id}")
    fun revoke(request: HttpServletRequest, @PathVariable id: UUID): ResponseEntity<Void> =
        if (sessions.revoke(request.currentUser().userId, id)) {
            Audit.record("session-revoked", request.currentUser().userId, "session" to id)
            ResponseEntity.noContent().build()
        } else throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such session")

    /** "Sign out everywhere": every session of the person, this one included. */
    @DeleteMapping("/sessions")
    fun revokeAll(request: HttpServletRequest): ResponseEntity<Void> {
        val n = sessions.revokeAll(request.currentUser().userId)
        Audit.record("sessions-revoked-all", request.currentUser().userId, "count" to n)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/sessions")
    fun list(request: HttpServletRequest): List<SessionItem> {
        val me = request.currentUser()
        return sessions.sessionsOf(me.userId).map { SessionItem(it.id, it.deviceId, it.deviceName, it.createdAt, it.lastUsedAt, it.id == me.sessionId) }
    }
}
