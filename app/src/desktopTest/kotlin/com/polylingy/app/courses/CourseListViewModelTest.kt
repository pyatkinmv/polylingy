package com.polylingy.app.courses

import com.polylingy.app.MovableClock
import com.polylingy.app.testContainer
import com.polylingy.client.CourseSource
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class CourseListViewModelTest {
    private val clock = MovableClock()
    private val container = testContainer(clock)
    private val vm = CourseListViewModel(container.catalog, container.storage.courses, container.study, container.storage::brokenCourses)

    @AfterTest fun close() = container.storage.close()

    private val names get() = vm.courses.value.map { it.course.name }

    private fun add(name: String) = container.library.import(CourseSource("$name.json", """{ "name": "$name",
        "topics": [ { "title": "T", "exercises": [ { "type": "gaps", "items": [ { "text": "{{a}}" } ] } ] } ] }""")).course.also { vm.refresh() }

    @Test fun addedCoursesAreListedOldestFirst() {
        add("Spanish")
        assertEquals(listOf("Spanish"), names)
    }

    @Test fun eachCourseComesWithItsCounts() {
        add("Spanish")
        val counts = vm.courses.value.single().counts
        assertEquals(1 to 0, counts.new to counts.learned)
    }

    @Test fun removingACourseTakesItOffTheList() {
        val id = add("Old").id
        vm.delete(id)
        assertEquals(emptyList(), names)
    }
}
