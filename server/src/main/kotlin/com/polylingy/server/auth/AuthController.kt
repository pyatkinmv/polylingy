package com.polylingy.server.auth

import com.polylingy.server.auth.api.currentUser
import com.polylingy.server.web.ApiException
import jakarta.servlet.http.HttpServletRequest
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

data class DevLoginRequest(val email: String, val deviceId: UUID, val deviceName: String = "device")
data class SessionResponse(val userId: UUID, val sessionId: UUID, val sessionToken: String)
data class SessionItem(val id: UUID, val deviceId: UUID, val deviceName: String, val createdAt: Instant, val lastUsedAt: Instant, val current: Boolean)

@RestController
@RequestMapping("/api/v1")
class AuthController(
    private val sessions: SessionService,
    @Value("\${polylingy.auth.dev-login:false}") private val devLogin: Boolean,
) {
    /** Sign-in without Google, only where the server is started for development or tests (`polylingy.auth.dev-login=true`). */
    @PostMapping("/auth/dev")
    fun dev(@RequestBody body: DevLoginRequest): SessionResponse {
        if (!devLogin) throw ApiException(HttpStatus.NOT_FOUND, "not-found", "No such path")
        val s = sessions.signIn("dev", body.email.trim().lowercase(), body.email.trim(), body.deviceId, body.deviceName)
        return SessionResponse(s.userId, s.sessionId, s.token)
    }

    @GetMapping("/sessions")
    fun list(request: HttpServletRequest): List<SessionItem> {
        val me = request.currentUser()
        return sessions.sessionsOf(me.userId).map { SessionItem(it.id, it.deviceId, it.deviceName, it.createdAt, it.lastUsedAt, it.id == me.sessionId) }
    }
}
