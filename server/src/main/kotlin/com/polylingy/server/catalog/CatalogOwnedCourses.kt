package com.polylingy.server.catalog

import com.polylingy.server.catalog.api.OwnedCourse
import com.polylingy.server.catalog.api.OwnedCourses
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class CatalogOwnedCourses(private val db: JdbcClient) : OwnedCourses {
    override fun latest(userId: UUID, courseId: UUID): OwnedCourse? =
        db.sql(
            """SELECT c.name, v.body FROM courses c JOIN course_versions v ON v.course_id = c.id AND v.version = (SELECT max(version) FROM course_versions WHERE course_id = c.id)
               WHERE c.id = :id AND c.owner_user_id = :user AND c.deleted_at IS NULL""",
        ).param("id", courseId).param("user", userId).query { rs, _ -> OwnedCourse(rs.getString("name"), rs.getString("body")) }.optional().orElse(null)
}
