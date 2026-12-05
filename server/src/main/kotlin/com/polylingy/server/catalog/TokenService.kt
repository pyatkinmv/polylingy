package com.polylingy.server.catalog

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.UUID

data class TokenInfo(val id: UUID, val name: String, val createdAt: Instant, val revoked: Boolean)

/** The author's tokens for publishing (D21): random, shown once at creation; only the SHA-256 is stored. */
@Service
class TokenService(private val db: JdbcClient) {
    private val random = SecureRandom()

    private fun hash(token: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(token.toByteArray()))

    /** A new token for [userId]; the text is returned here and nowhere else. */
    fun create(userId: UUID, name: String): Pair<UUID, String> {
        val token = "plp_" + Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
        val id = UUID.randomUUID()
        db.sql("INSERT INTO publish_tokens(id, user_id, token_hash, name) VALUES (:id, :u, :h, :n)")
            .param("id", id).param("u", userId).param("h", hash(token)).param("n", name.take(100)).update()
        return id to token
    }

    /** The owner of a live token, or null. */
    fun authenticate(token: String): UUID? =
        db.sql("SELECT user_id FROM publish_tokens WHERE token_hash = :h AND revoked_at IS NULL AND scope = 'publish'")
            .param("h", hash(token)).query(UUID::class.java).optional().orElse(null)

    fun list(userId: UUID): List<TokenInfo> =
        db.sql("SELECT id, name, created_at, revoked_at FROM publish_tokens WHERE user_id = :u ORDER BY created_at")
            .param("u", userId).query { rs, _ ->
                TokenInfo(UUID.fromString(rs.getString("id")), rs.getString("name"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("revoked_at") != null)
            }.list()

    /** True when a token of [userId] was revoked now; someone else's id changes nothing. */
    fun revoke(userId: UUID, id: UUID): Boolean =
        db.sql("UPDATE publish_tokens SET revoked_at = now() WHERE id = :id AND user_id = :u AND revoked_at IS NULL").param("id", id).param("u", userId).update() > 0
}
