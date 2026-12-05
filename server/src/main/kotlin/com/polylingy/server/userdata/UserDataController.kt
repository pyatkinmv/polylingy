package com.polylingy.server.userdata

import com.polylingy.server.auth.api.currentUser
import com.polylingy.server.web.ApiException
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

/** The body of settings is the course's rules as JSON text; the server doesn't read it. */
data class SettingsWire(val courseId: UUID, val updatedAt: String, val body: String)
data class SettingsPut(val updatedAt: String, val body: String)
data class MyCourseWire(val courseId: UUID, val present: Boolean, val changedAt: String)
data class MyCoursePut(val present: Boolean, val changedAt: String)

private const val MAX_SETTINGS_CHARS = 20_000

@RestController
@RequestMapping("/api/v1/sync")
class UserDataController(private val data: UserDataService) {
    private fun instant(text: String) = try { Instant.parse(text) } catch (e: Exception) { throw ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "invalid-time", "Not a time like 2026-12-03T10:00:00Z: $text") }

    @GetMapping("/settings")
    fun settings(request: HttpServletRequest) = data.settings(request.currentUser().userId).map { SettingsWire(it.courseId, it.updatedAt.toString(), it.body) }

    @PutMapping("/settings/{courseId}")
    fun putSettings(request: HttpServletRequest, @PathVariable courseId: UUID, @RequestBody body: SettingsPut): SettingsWire {
        if (body.body.length > MAX_SETTINGS_CHARS) throw ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "too-large", "Settings are at most $MAX_SETTINGS_CHARS characters")
        val row = data.putSettings(request.currentUser().userId, SettingsRow(courseId, instant(body.updatedAt), body.body))
        return SettingsWire(row.courseId, row.updatedAt.toString(), row.body)
    }

    @GetMapping("/my-courses")
    fun myCourses(request: HttpServletRequest) = data.myCourses(request.currentUser().userId).map { MyCourseWire(it.courseId, it.present, it.changedAt.toString()) }

    @PutMapping("/my-courses/{courseId}")
    fun putMyCourse(request: HttpServletRequest, @PathVariable courseId: UUID, @RequestBody body: MyCoursePut): MyCourseWire {
        val row = data.putMyCourse(request.currentUser().userId, MyCourseRow(courseId, body.present, instant(body.changedAt)))
        return MyCourseWire(row.courseId, row.present, row.changedAt.toString())
    }
}
