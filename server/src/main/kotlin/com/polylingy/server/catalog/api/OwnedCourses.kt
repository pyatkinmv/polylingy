package com.polylingy.server.catalog.api

import java.util.UUID

/** The latest version of a course of the catalog: its [name] and its document ([json], `course.json` as the server stored it). */
class OwnedCourse(val name: String, val json: String)

/** What a person finds when they ask for a course as its owner. */
sealed interface OwnedLookup {
    /** The course is theirs: its latest version. */
    class Mine(val course: OwnedCourse) : OwnedLookup

    /** The course exists but belongs to someone else (the catalog is public, so saying so reveals nothing). */
    data object NotMine : OwnedLookup

    /** There is no such course, or it was deleted. */
    data object Missing : OwnedLookup
}

/** What other components may ask of the catalog: a course as its owner, told apart from someone else's and from none. */
interface OwnedCourses {
    fun latest(userId: UUID, courseId: UUID): OwnedLookup
}
