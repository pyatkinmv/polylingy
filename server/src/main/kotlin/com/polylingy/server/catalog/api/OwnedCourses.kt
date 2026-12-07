package com.polylingy.server.catalog.api

import java.util.UUID

/** The latest version of a course of the catalog: its [name] and its document ([json], `course.json` as the server stored it). */
class OwnedCourse(val name: String, val json: String)

/** What other components may ask of the catalog: a course of this person (the owner), or nothing for a missing, deleted or someone else's course. */
interface OwnedCourses {
    fun latest(userId: UUID, courseId: UUID): OwnedCourse?
}
