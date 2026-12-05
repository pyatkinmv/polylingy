package com.polylingy.app.courses

import androidx.lifecycle.ViewModel
import com.polylingy.client.BrokenCourse
import com.polylingy.client.Library
import com.polylingy.core.content.Course
import com.polylingy.core.ports.CourseRepository
import com.polylingy.core.study.ProgressCounts
import com.polylingy.core.study.StudyService
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger {}

/** A course on the list with how it stands today. */
data class CourseRow(val course: Course, val counts: ProgressCounts)

class CourseListViewModel(
    private val library: Library,
    private val repository: CourseRepository,
    private val study: StudyService,
    private val brokenCourses: () -> List<BrokenCourse>,
    /** Days in a row with answers, for the header; 0 when it is not known. */
    private val streak: () -> Int = { 0 },
) : ViewModel() {
    private val _courses = MutableStateFlow(load())
    private val _broken = MutableStateFlow(brokenCourses())
    private val _streak = MutableStateFlow(streak())

    val streakDays: StateFlow<Int> = _streak.asStateFlow()

    /** Oldest course first. */
    val courses: StateFlow<List<CourseRow>> = _courses.asStateFlow()

    /** Stored courses this version can't read; shown so they can be looked at and removed. */
    val broken: StateFlow<List<BrokenCourse>> = _broken.asStateFlow()

    fun delete(courseId: Uuid) {
        log.info { "User removes course $courseId from this device" }
        library.remove(courseId)
        refresh()
    }

    fun refresh() {
        _courses.value = load()
        _broken.value = brokenCourses()
        _streak.value = streak()
    }

    private fun load() = repository.all().sortedBy { it.createdAt }.map { course ->
        CourseRow(course, study.progress(course.id)?.counts ?: ProgressCounts(0, 0, 0, 0, 0, null, null))
    }
}
