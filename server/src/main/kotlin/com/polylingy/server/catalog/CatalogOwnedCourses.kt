package com.polylingy.server.catalog

import com.polylingy.server.catalog.api.OwnedCourse
import com.polylingy.server.catalog.api.OwnedCourses
import com.polylingy.server.catalog.api.OwnedLookup
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class CatalogOwnedCourses(private val db: JdbcClient) : OwnedCourses {
    override fun latest(userId: UUID, courseId: UUID): OwnedLookup {
        val row = db.sql(
            """SELECT c.name, c.owner_user_id, v.body FROM courses c JOIN course_versions v ON v.course_id = c.id AND v.version = (SELECT max(version) FROM course_versions WHERE course_id = c.id)
               WHERE c.id = :id AND c.deleted_at IS NULL""",
        ).param("id", courseId).query { rs, _ -> Triple(rs.getString("name"), UUID.fromString(rs.getString("owner_user_id")), rs.getString("body")) }.optional().orElse(null)
            ?: return OwnedLookup.Missing
        return if (row.second == userId) OwnedLookup.Mine(OwnedCourse(row.first, row.third)) else OwnedLookup.NotMine
    }
}
