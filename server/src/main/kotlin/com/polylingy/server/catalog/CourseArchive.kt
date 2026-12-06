package com.polylingy.server.catalog

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * A course file kept on disk: its `course.json` (read into memory, a few megabytes) and the files next to it (`images/…`, `audio/…`), which are only
 * ever read as streams, one at a time. A course may be 400 MB (D26); what the server holds in memory does not depend on that.
 * Closing it closes the file; the file itself belongs to whoever made it.
 */
class CourseArchive private constructor(val json: String, private val zip: ZipFile?, private val entries: Map<String, ZipEntry>) : AutoCloseable {
    /** The names of the files next to `course.json`, as they are written in the course. */
    val fileNames: Set<String> get() = entries.keys

    private var counted = 0L

    /** A small file of the archive whole, or null when it is missing; at most [limit] + 1 bytes are read, so a bigger one shows by its size. */
    fun readSmall(name: String, limit: Int): ByteArray? = entries[name]?.let { entry -> zip!!.getInputStream(entry).use { it.readNBytes(limit + 1) } }

    /** Calls [block] with every file, in the order of their names, and its bytes as a stream; stops with [ArchiveTooLarge] when what is read adds up to too much. */
    fun forEachFile(block: (name: String, bytes: InputStream) -> Unit) {
        counted = 0
        entries.toSortedMap().forEach { (name, entry) -> zip!!.getInputStream(entry).use { block(name, counting(it)) } }
    }

    /** Writes the course as a zip to [out] (a file, not memory), with [courseJson] as its `course.json`. */
    fun writeZip(out: OutputStream, courseJson: String = json) {
        ZipOutputStream(out).use { target ->
            target.putNextEntry(ZipEntry(COURSE_FILE))
            target.write(courseJson.toByteArray())
            target.closeEntry()
            forEachFile { name, bytes ->
                target.putNextEntry(ZipEntry(name))
                bytes.transferTo(target)
                target.closeEntry()
            }
        }
    }

    /** What is really read, not what the zip says about itself: a small archive may not be a bomb. */
    private fun counting(source: InputStream): InputStream = object : FilterInputStream(source) {
        private fun add(n: Int) {
            if (n > 0) {
                counted += n
                if (counted > MAX_UNPACKED) throw ArchiveTooLarge()
            }
        }

        override fun read(): Int = super.read().also { if (it >= 0) add(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also(::add)
    }

    override fun close() {
        zip?.close()
    }

    companion object {
        const val COURSE_FILE = "course.json"

        /** Limit of what an archive may unpack to (D26: 400 MB). */
        const val MAX_UNPACKED = 400L * 1024 * 1024

        /** `course.json` itself (and a bare JSON file) is read whole: a few megabytes in practice. */
        const val MAX_JSON = 64L * 1024 * 1024

        /**
         * Opens an uploaded file: a zip with `course.json`, or a bare JSON. Returns null for a file that is not one or has no `course.json`;
         * throws [ArchiveTooLarge] when it declares more than [MAX_UNPACKED] (what it really unpacks to is counted as it is read).
         */
        fun open(path: Path): CourseArchive? {
            val head = Files.newInputStream(path).use { it.readNBytes(2) }
            if (!(head.size == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte())) {
                if (Files.size(path) > MAX_JSON) return null
                return CourseArchive(Files.readString(path), null, emptyMap())
            }
            val zip = try {
                ZipFile(path.toFile())
            } catch (e: ZipException) {
                return null
            } catch (e: IOException) {
                return null
            }
            try {
                val all = zip.entries().asSequence().filter { !it.isDirectory }.associateBy { it.name.replace('\\', '/') }
                if (all.values.sumOf { maxOf(it.size, 0L) } > MAX_UNPACKED) throw ArchiveTooLarge()
                val jsonEntry = all[COURSE_FILE]
                if (jsonEntry == null) {
                    zip.close()
                    return null
                }
                if (jsonEntry.size > MAX_JSON) throw ArchiveTooLarge()
                val json = zip.getInputStream(jsonEntry).use { it.readNBytes(MAX_JSON.toInt() + 1) }
                if (json.size > MAX_JSON) throw ArchiveTooLarge()
                val files = all.filterKeys { it != COURSE_FILE && !it.startsWith("/") && ".." !in it.split('/') }
                return CourseArchive(json.toString(Charsets.UTF_8), zip, files)
            } catch (e: Throwable) {
                zip.close()
                throw e
            }
        }
    }
}

class ArchiveTooLarge : RuntimeException("The archive unpacks to more than ${CourseArchive.MAX_UNPACKED / (1024 * 1024)} MB")
