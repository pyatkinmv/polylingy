package com.polylingy.server.auth

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Timestamp
import java.time.Instant
import java.util.Base64
import java.util.UUID

/** A device's session as the learner sees it in the list of devices (docs/server-and-sync.md, D25). */
data class SessionInfo(val id: UUID, val deviceId: UUID, val deviceName: String, val createdAt: Instant, val lastUsedAt: Instant)

data class NewSession(val userId: UUID, val sessionId: UUID, val token: String)

/**
 * Users, their ways of signing in and their sessions (tables `users`, `user_identities`, `sessions`). A session is a random token
 * shown once; only its hash is stored. Sessions have no expiry, they end when revoked (D25).
 */
@Service
class SessionService(private val db: JdbcClient) {
    private val random = SecureRandom()

    private fun hash(token: String) = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    /** Finds the user of [provider]/[subject] or creates one, and opens a session for the device. */
    @Transactional
    fun signIn(provider: String, subject: String, email: String?, deviceId: UUID, deviceName: String): NewSession {
        val userId = db.sql("SELECT user_id FROM user_identities WHERE provider = :p AND subject = :s")
            .param("p", provider).param("s", subject).query(UUID::class.java).optional().orElseGet {
                val id = UUID.randomUUID()
                db.sql("INSERT INTO users(id) VALUES (:id)").param("id", id).update()
                db.sql("INSERT INTO user_identities(user_id, provider, subject, email) VALUES (:u, :p, :s, :e)")
                    .param("u", id).param("p", provider).param("s", subject).param("e", email).update()
                id
            }
        val bytes = ByteArray(32).also(random::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val sessionId = UUID.randomUUID()
        db.sql("INSERT INTO sessions(id, user_id, token_hash, device_id, device_name) VALUES (:id, :u, :h, :d, :n)")
            .param("id", sessionId).param("u", userId).param("h", hash(token)).param("d", deviceId).param("n", deviceName.take(100)).update()
        return NewSession(userId, sessionId, token)
    }

    /** Dev login only: lets [userId] publish (in production the flag is set by hand in the database). */
    fun allowPublishing(userId: UUID) { db.sql("UPDATE users SET can_publish = true WHERE id = :id").param("id", userId).update() }

    /** Dev login only: lets [userId] use the AI (in production the flag is set by hand in the database). */
    fun allowAi(userId: UUID) { db.sql("UPDATE users SET can_use_ai = true WHERE id = :id").param("id", userId).update() }

    /** The user and session of a token, or null when it is unknown or revoked; notes the moment of use. */
    fun authenticate(token: String): Pair<UUID, UUID>? {
        val row = db.sql("SELECT id, user_id FROM sessions WHERE token_hash = :h AND revoked_at IS NULL")
            .param("h", hash(token)).query { rs, _ -> UUID.fromString(rs.getString("id")) to UUID.fromString(rs.getString("user_id")) }.optional().orElse(null)
            ?: return null
        db.sql("UPDATE sessions SET last_used_at = now() WHERE id = :id").param("id", row.first).update()
        return row.second to row.first
    }

    /** Ends one session of [userId]; true when there was a live one (someone else's id changes nothing). */
    fun revoke(userId: UUID, sessionId: UUID): Boolean =
        db.sql("UPDATE sessions SET revoked_at = now() WHERE id = :id AND user_id = :u AND revoked_at IS NULL").param("id", sessionId).param("u", userId).update() > 0

    /** Ends every live session of [userId], this one too ("sign out everywhere", D25). */
    fun revokeAll(userId: UUID): Int =
        db.sql("UPDATE sessions SET revoked_at = now() WHERE user_id = :u AND revoked_at IS NULL").param("u", userId).update()

    fun sessionsOf(userId: UUID): List<SessionInfo> =
        db.sql("SELECT id, device_id, device_name, created_at, last_used_at FROM sessions WHERE user_id = :u AND revoked_at IS NULL ORDER BY created_at")
            .param("u", userId).query { rs, _ ->
                SessionInfo(
                    UUID.fromString(rs.getString("id")), UUID.fromString(rs.getString("device_id")), rs.getString("device_name"),
                    rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("last_used_at").toInstant(),
                )
            }.list()
}
