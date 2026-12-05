package com.polylingy.server.journal

import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.sync.RawEvent
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import kotlin.time.toJavaInstant
import kotlin.uuid.toJavaUuid

data class StoredEvent(val seq: Long, val receivedAt: Instant, val json: String)
data class Page(val events: List<StoredEvent>, val lastSeq: Long, val more: Boolean)
data class Pushed(val accepted: Int, val duplicates: Int)

/**
 * The journal of a learner (table `journal`). An event is stored once (the same `eventId` is skipped) and numbered in order of arrival:
 * the numbers are taken under the lock of the learner's row, so two pushes of one learner go one after another and a client that asks
 * "after N" can never miss an event that is committed later with a smaller number (docs/server-i3-plan.md, section 3).
 */
@Service
class JournalService(private val db: JdbcClient) {
    @Transactional
    fun push(userId: UUID, events: List<RawEvent>): Pushed {
        var seq = db.sql("SELECT journal_seq FROM users WHERE id = :u FOR UPDATE").param("u", userId).query(Long::class.java).single()
        var accepted = 0
        for (e in events) {
            val occurredAt = ZonedInstant.parse(e.occurredAt).instant
            val inserted = db.sql(
                """INSERT INTO journal(user_id, seq, event_id, device_id, occurred_at, schema_version, event_type, course_id, body)
                   VALUES (:u, :seq, :id, :d, :at, :sv, :t, :c, :b) ON CONFLICT (user_id, event_id) DO NOTHING""",
            )
                .param("u", userId).param("seq", seq + 1).param("id", e.eventId.toJavaUuid()).param("d", e.deviceId.toJavaUuid())
                .param("at", Timestamp.from(occurredAt.toJavaInstant()))
                .param("sv", e.schemaVersion).param("t", e.eventType).param("c", e.courseId?.toJavaUuid(), java.sql.Types.OTHER).param("b", e.json).update()
            if (inserted == 1) { seq++; accepted++ }
        }
        if (accepted > 0) db.sql("UPDATE users SET journal_seq = :s WHERE id = :u").param("s", seq).param("u", userId).update()
        return Pushed(accepted, events.size - accepted)
    }

    fun pull(userId: UUID, after: Long, limit: Int): Page {
        val rows = db.sql("SELECT seq, received_at, body FROM journal WHERE user_id = :u AND seq > :a ORDER BY seq LIMIT :l")
            .param("u", userId).param("a", after).param("l", limit + 1)
            .query { rs, _ -> StoredEvent(rs.getLong("seq"), rs.getTimestamp("received_at").toInstant(), rs.getString("body")) }.list()
        val page = rows.take(limit)
        return Page(page, page.lastOrNull()?.seq ?: after, more = rows.size > limit)
    }
}
