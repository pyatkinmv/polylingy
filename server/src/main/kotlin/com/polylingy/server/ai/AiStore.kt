package com.polylingy.server.ai

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

class Preset(val slug: String, val title: String, val description: String, val prompt: String, val model: String, val thinkingBudget: Int?)

sealed interface Reservation {
    /** The request is written down and counted; [id] is its row. */
    class Reserved(val id: UUID, val usedToday: Int) : Reservation

    /** The same request was already answered: its answer, as it was stored. */
    class Replay(val answer: String) : Reservation

    /** The key of this request belongs to an earlier one that was not answered (or whose answer is no longer kept). */
    object KeyUsed : Reservation

    class Exceeded(val global: Boolean) : Reservation
}

/** The tables of the AI: presets, who may use it, and the requests with their quota. */
@Repository
class AiStore(private val db: JdbcClient) {
    fun mayUseAi(userId: UUID): Boolean =
        db.sql("SELECT can_use_ai FROM users WHERE id = :id").param("id", userId).query(Boolean::class.java).optional().orElse(false)

    fun presets(): List<Preset> =
        db.sql("SELECT slug, title, description, prompt, model, thinking_budget FROM ai_presets WHERE enabled ORDER BY title").query { rs, _ -> preset(rs) }.list()

    fun preset(slug: String): Preset? =
        db.sql("SELECT slug, title, description, prompt, model, thinking_budget FROM ai_presets WHERE enabled AND slug = :slug").param("slug", slug)
            .query { rs, _ -> preset(rs) }.optional().orElse(null)

    private fun preset(rs: java.sql.ResultSet) = Preset(
        rs.getString("slug"), rs.getString("title"), rs.getString("description"), rs.getString("prompt"), rs.getString("model"),
        rs.getInt("thinking_budget").takeUnless { rs.wasNull() },
    )

    fun usedToday(userId: UUID, dayStart: Instant): Int =
        db.sql("SELECT count(*) FROM ai_requests WHERE user_id = :u AND created_at >= :d AND status IN ('started', 'ok', 'invalid')")
            .param("u", userId).param("d", java.sql.Timestamp.from(dayStart)).query(Int::class.java).single()

    /**
     * Writes the request down and counts it, if the person and everybody together are still under their limits. Two requests at the very same
     * moment may both get in just under a limit: the limits guard the bill, they are not a ledger.
     */
    fun reserve(
        userId: UUID, requestKey: UUID, now: Instant, dayStart: Instant, preset: Preset, courseId: UUID, requestText: String, perUser: Int, global: Int,
    ): Reservation {
        db.sql("SELECT status, response_text FROM ai_requests WHERE user_id = :u AND request_key = :k").param("u", userId).param("k", requestKey)
            .query { rs, _ -> rs.getString("status") to rs.getString("response_text") }.optional().orElse(null)?.let { (status, answer) ->
                return if (status == "ok" && answer != null) Reservation.Replay(answer) else Reservation.KeyUsed
            }
        val id = UUID.randomUUID()
        val inserted = db.sql(
            """INSERT INTO ai_requests(id, user_id, request_key, created_at, preset_slug, model, course_id, status, request_text)
               SELECT :id, :u, :k, :now, :preset, :model, :course, 'started', :text
               WHERE (SELECT count(*) FROM ai_requests WHERE user_id = :u AND created_at >= :day AND status IN ('started', 'ok', 'invalid')) < :perUser
                 AND (SELECT count(*) FROM ai_requests WHERE created_at >= :day AND status IN ('started', 'ok', 'invalid')) < :global""",
        ).param("id", id).param("u", userId).param("k", requestKey).param("now", java.sql.Timestamp.from(now)).param("preset", preset.slug).param("model", preset.model)
            .param("course", courseId).param("text", requestText).param("day", java.sql.Timestamp.from(dayStart)).param("perUser", perUser).param("global", global).update()
        if (inserted == 1) return Reservation.Reserved(id, usedToday(userId, dayStart))
        val mine = usedToday(userId, dayStart)
        return Reservation.Exceeded(global = mine < perUser)
    }

    fun finish(id: UUID, status: String, attempts: Int, tokens: Triple<Int?, Int?, Int?>, millis: Long, responseText: String?) {
        db.sql(
            """UPDATE ai_requests SET status = :s, attempts = :a, input_tokens = :i, output_tokens = :o, thinking_tokens = :t, duration_ms = :ms, response_text = :r WHERE id = :id""",
        ).param("s", status).param("a", attempts).param("i", tokens.first, java.sql.Types.INTEGER).param("o", tokens.second, java.sql.Types.INTEGER)
            .param("t", tokens.third, java.sql.Types.INTEGER).param("ms", millis.toInt()).param("r", responseText).param("id", id).update()
    }

    /** Forgets the texts of requests older than [before]; what is left of them (who, when, how many tokens) is no personal text. Returns the number of rows changed. */
    fun forgetTexts(before: Instant): Int =
        db.sql("UPDATE ai_requests SET request_text = NULL, response_text = NULL WHERE created_at < :t AND (request_text IS NOT NULL OR response_text IS NOT NULL)")
            .param("t", java.sql.Timestamp.from(before)).update()
}
