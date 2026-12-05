package com.polylingy.server.userdata

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

data class SettingsRow(val courseId: UUID, val updatedAt: Instant, val body: String)
data class MyCourseRow(val courseId: UUID, val present: Boolean, val changedAt: Instant)

/**
 * A learner's settings of each course and the list "my courses" (tables `user_settings`, `user_courses`). In both the later change
 * wins, whole; a change that is not later than what is held is ignored and the held row is returned (D15, D16).
 */
@Service
class UserDataService(private val db: JdbcClient) {
    fun settings(userId: UUID): List<SettingsRow> =
        db.sql("SELECT course_id, updated_at, body FROM user_settings WHERE user_id = :u ORDER BY course_id").param("u", userId)
            .query { rs, _ -> SettingsRow(UUID.fromString(rs.getString("course_id")), rs.getTimestamp("updated_at").toInstant(), rs.getString("body")) }.list()

    fun putSettings(userId: UUID, row: SettingsRow): SettingsRow {
        db.sql(
            """INSERT INTO user_settings(user_id, course_id, updated_at, body) VALUES (:u, :c, :t, :b)
               ON CONFLICT (user_id, course_id) DO UPDATE SET updated_at = excluded.updated_at, body = excluded.body
               WHERE excluded.updated_at >= user_settings.updated_at""",
        ).param("u", userId).param("c", row.courseId).param("t", Timestamp.from(row.updatedAt)).param("b", row.body).update()
        return settings(userId).first { it.courseId == row.courseId }
    }

    fun myCourses(userId: UUID): List<MyCourseRow> =
        db.sql("SELECT course_id, present, changed_at FROM user_courses WHERE user_id = :u ORDER BY course_id").param("u", userId)
            .query { rs, _ -> MyCourseRow(UUID.fromString(rs.getString("course_id")), rs.getBoolean("present"), rs.getTimestamp("changed_at").toInstant()) }.list()

    fun putMyCourse(userId: UUID, row: MyCourseRow): MyCourseRow {
        db.sql(
            """INSERT INTO user_courses(user_id, course_id, present, changed_at) VALUES (:u, :c, :p, :t)
               ON CONFLICT (user_id, course_id) DO UPDATE SET present = excluded.present, changed_at = excluded.changed_at
               WHERE excluded.changed_at >= user_courses.changed_at""",
        ).param("u", userId).param("c", row.courseId).param("p", row.present).param("t", Timestamp.from(row.changedAt)).update()
        return myCourses(userId).first { it.courseId == row.courseId }
    }
}
