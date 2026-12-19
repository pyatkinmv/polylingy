package com.polylingy.server.catalog.api

import java.util.UUID

/** The latest version of a course of the catalog: its [name] and its document ([json], `course.json` as the server stored it). */
class CatalogCourse(val name: String, val json: String)

/** What other components may ask of the catalog: the latest version of a course, or that there is none (no such course, or it was deleted). */
interface CatalogCourses {
    fun latest(courseId: UUID): CatalogCourse?
}
