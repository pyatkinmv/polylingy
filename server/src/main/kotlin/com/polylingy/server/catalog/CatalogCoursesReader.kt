package com.polylingy.server.catalog

import com.polylingy.server.catalog.api.CatalogCourse
import com.polylingy.server.catalog.api.CatalogCourses
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class CatalogCoursesReader(private val db: JdbcClient) : CatalogCourses {
    override fun latest(courseId: UUID): CatalogCourse? =
        db.sql(
            """SELECT c.name, v.body FROM courses c JOIN course_versions v ON v.course_id = c.id AND v.version = (SELECT max(version) FROM course_versions WHERE course_id = c.id)
               WHERE c.id = :id AND c.deleted_at IS NULL""",
        ).param("id", courseId).query { rs, _ -> CatalogCourse(rs.getString("name"), rs.getString("body")) }.optional().orElse(null)
}
