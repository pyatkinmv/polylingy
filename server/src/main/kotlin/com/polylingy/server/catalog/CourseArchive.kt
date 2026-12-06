package com.polylingy.server.catalog

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A course file: its `course.json` and the files next to it (`images/…`, `audio/…`). */
class CourseArchive(val json: String, val files: Map<String, ByteArray>) {
    /** Writes the course as a zip to [out] (a file, not memory: a course may be tens of megabytes), with [courseJson] as its `course.json`. */
    fun writeZip(out: OutputStream, courseJson: String = json) {
        ZipOutputStream(out).use { zip ->
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            add(COURSE_FILE, courseJson.toByteArray())
            files.toSortedMap().forEach { (name, bytes) -> add(name, bytes) }
        }
    }

    companion object {
        const val COURSE_FILE = "course.json"

        /** Limit of what an archive may unpack to (D26: 400 MB); a small archive may not be a bomb. */
        const val MAX_UNPACKED = 400L * 1024 * 1024

        /**
         * Reads an uploaded file: a zip with `course.json`, or a bare JSON. Returns null for a zip that is not one or has no `course.json`;
         * throws [ArchiveTooLarge] when it unpacks to more than [MAX_UNPACKED].
         */
        fun read(bytes: ByteArray): CourseArchive? {
            if (bytes.size < 4 || !(bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())) {
                return CourseArchive(bytes.toString(Charsets.UTF_8), emptyMap())
            }
            val files = LinkedHashMap<String, ByteArray>()
            var total = 0L
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    if (entry.isDirectory) return@forEach
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_UNPACKED) throw ArchiveTooLarge()
                        out.write(buffer, 0, n)
                    }
                    files[entry.name.replace('\\', '/')] = out.toByteArray()
                }
            }
            val json = files.remove(COURSE_FILE) ?: return null
            return CourseArchive(json.toString(Charsets.UTF_8), files.filterKeys { !it.startsWith("/") && ".." !in it.split('/') })
        }
    }
}

class ArchiveTooLarge : RuntimeException("The archive unpacks to more than ${CourseArchive.MAX_UNPACKED / (1024 * 1024)} MB")
