package com.polylingy.core.content

import kotlinx.serialization.json.JsonObject

/**
 * A change of how a course is written that older courses do not have: [apply] turns the document written before [since]
 * into the one written from it on (a field renamed, moved, merged). The course file has no format number: a course is
 * known by [Course.minAppVersion], the version of the app that checked it when it was saved, so a document older than
 * [since] is the one with `minAppVersion` below it.
 */
class CourseMigration(val since: AppVersion, val apply: (JsonObject) -> JsonObject)

/**
 * The migrations of the course document, oldest first. A change that only adds (an optional field, a new kind of block)
 * needs none: only a newer app reads it, and an older one is stopped by [Course.minAppVersion].
 * Add a row, with a file of the old way of writing in the tests, for every change that is not only an addition.
 */
object CourseMigrations {
    val ALL: List<CourseMigration> = emptyList()

    /** [root] as it is written by the app that has [migrations], given the version the course was stamped with. */
    fun apply(root: JsonObject, minAppVersion: AppVersion?, migrations: List<CourseMigration> = ALL): JsonObject {
        if (minAppVersion == null) return root
        return migrations.sortedBy { it.since }.fold(root) { doc, m -> if (minAppVersion < m.since) m.apply(doc) else doc }
    }
}
