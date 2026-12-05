package com.polylingy.app.courses

import androidx.lifecycle.ViewModel
import com.polylingy.client.BrokenCourse
import com.polylingy.client.Library
import com.polylingy.core.content.Course
import com.polylingy.core.ports.CourseRepository
import com.polylingy.core.study.ProgressCounts
import com.polylingy.core.study.StudyService
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update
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
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    // Its own scope: the desktop has no Main dispatcher, and the state flows take updates from any thread.
    private val scope = CoroutineScope(SupervisorJob() + io)

    override fun onCleared() = scope.cancel()

    private val _courses = MutableStateFlow(load())
    private val _broken = MutableStateFlow(brokenCourses())
    private val _streak = MutableStateFlow(streak())

    val streakDays: StateFlow<Int> = _streak.asStateFlow()

    /** Oldest course first. */
    val courses: StateFlow<List<CourseRow>> = _courses.asStateFlow()

    /** Stored courses this version can't read; shown so they can be looked at and removed. */
    val broken: StateFlow<List<BrokenCourse>> = _broken.asStateFlow()

    private val _updates = MutableStateFlow<Map<Uuid, Int>>(emptyMap())

    /** Courses of the list that the library has a newer version of (id to that version); found in the background, empty while offline. */
    val updates: StateFlow<Map<Uuid, Int>> = _updates.asStateFlow()

    private val _gone = MutableStateFlow<Set<Uuid>>(emptySet())

    /** Courses that came from the library and are no longer in it; they stay here with their progress. */
    val gone: StateFlow<Set<Uuid>> = _gone.asStateFlow()

    private val _updating = MutableStateFlow<Set<Uuid>>(emptySet())

    /** Courses being updated now. */
    val updating: StateFlow<Set<Uuid>> = _updating.asStateFlow()

    private val _updateFailure = MutableStateFlow<Pair<String, String>?>(null)

    /** The name of a course that couldn't be updated and why, until the message is closed. */
    val updateFailure: StateFlow<Pair<String, String>?> = _updateFailure.asStateFlow()

    fun dismissUpdateFailure() { _updateFailure.value = null }

    /** Brings the course to the library's version; its progress stays (ids stay). */
    fun update(courseId: Uuid) {
        if (courseId in _updating.value) return
        val name = _courses.value.firstOrNull { it.course.id == courseId }?.course?.name ?: "the course"
        log.info { "User updates course $courseId from the library" }
        _updating.update { it + courseId }
        scope.launch {
            try {
                library.install(courseId)
                _updates.update { it - courseId }
            } catch (e: Exception) {
                log.warn(e) { "Course $courseId couldn't be updated" }
                _updateFailure.value = name to (e.message ?: "Couldn't update the course")
            } finally {
                _updating.update { it - courseId }
                try { refresh(findUpdates = false) } catch (e: Exception) { log.warn(e) { "The course list couldn't be read after an update" } }
            }
        }
    }

    fun delete(courseId: Uuid) {
        log.info { "User removes course $courseId from this device" }
        library.remove(courseId)
        refresh()
    }

    fun refresh() = refresh(findUpdates = true)

    private fun refresh(findUpdates: Boolean) {
        _courses.value = load()
        _broken.value = brokenCourses()
        _streak.value = streak()
        if (findUpdates) scope.launch {
            try {
                library.status().let { _updates.value = it.updates; _gone.value = it.gone }
            } catch (e: Exception) {
                log.warn(e) { "The library's news about the courses couldn't be read" }
            }
        }
    }

    private fun load() = repository.all().sortedBy { it.createdAt }.map { course ->
        CourseRow(course, study.progress(course.id)?.counts ?: ProgressCounts(0, 0, 0, 0, 0, null, null))
    }
}
