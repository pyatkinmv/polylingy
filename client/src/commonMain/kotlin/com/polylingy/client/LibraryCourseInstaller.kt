package com.polylingy.client

import com.polylingy.core.ports.CourseRepository
import com.polylingy.core.sync.CourseInstaller
import com.polylingy.core.sync.PublishedCourse
import kotlin.uuid.Uuid

/**
 * Puts the courses of the catalog on this device through the course library, as an import or an update from a file does: pictures and
 * sounds are stored, a known course is replaced by the newer version with its progress kept (ids stay).
 */
class LibraryCourseInstaller(private val courses: CourseRepository, private val library: CourseLibrary) : CourseInstaller {
    override fun install(course: PublishedCourse, files: Map<String, ByteArray>) {
        val source = CourseSource("${course.id}.json", course.json, files)
        if (courses.get(course.id) == null) library.import(source) else library.update(course.id, source)
    }

    override fun remove(courseId: Uuid) = library.delete(courseId)
}
