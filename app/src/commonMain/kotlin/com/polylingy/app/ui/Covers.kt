package com.polylingy.app.ui

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import com.polylingy.app.ImageDecoder
import com.polylingy.client.CatalogEntry
import com.polylingy.client.CoverLibrary
import com.polylingy.core.content.Course
import com.polylingy.core.content.CourseUnit
import kotlin.uuid.Uuid

/**
 * The pictures on tiles: a course's own cover and its units' covers come from the files of the installed course; the cover of a course of the
 * library comes from [covers] (fetched in the background by [prepare]) and is drawn as soon as it is decoded, because what is decoded is state.
 */
class CoverImages(
    private val covers: CoverLibrary?,
    private val decoder: ImageDecoder,
    private val courseFile: (courseId: Uuid, src: String) -> ByteArray?,
) {
    private val fromLibrary = mutableStateMapOf<String, ImageBitmap>()
    private val fromCourses = mutableMapOf<Pair<Uuid, String>, ImageBitmap?>()

    fun ofCatalog(entry: CatalogEntry): ImageBitmap? = entry.cover?.let { fromLibrary[it] }

    fun ofCourse(course: Course): ImageBitmap? = course.cover?.let { local(course.id, it) }

    fun ofUnit(courseId: Uuid, unit: CourseUnit): ImageBitmap? = unit.cover?.let { local(courseId, it) }

    private fun local(courseId: Uuid, src: String): ImageBitmap? =
        fromCourses.getOrPut(courseId to src) { courseFile(courseId, src)?.let { runCatching { decoder.decode(it) }.getOrNull() } }

    /** Fetches what the device lacks and decodes the covers of [entries]; blocking, so it is called off the screen's thread. */
    fun prepare(entries: List<CatalogEntry>) {
        val library = covers ?: return
        for (name in library.ensure(entries)) {
            if (name in fromLibrary) continue
            library.bytes(name)?.let { bytes -> runCatching { decoder.decode(bytes) }.getOrNull() }?.let { fromLibrary[name] = it }
        }
    }

    companion object {
        val None = CoverImages(null, { null }) { _, _ -> null }
    }
}

val LocalCoverImages = staticCompositionLocalOf { CoverImages.None }
