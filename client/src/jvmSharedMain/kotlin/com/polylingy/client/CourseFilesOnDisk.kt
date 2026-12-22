package com.polylingy.client

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * The pictures and sounds of a downloaded course, left in the zip on the disk: the names are known at once, the bytes of a file are read when it is
 * asked for (`files[name]`) and let go of after use. A course of 400 MB is then never in memory, only the file being stored. It is a plain read-only
 * `Map`, so everything that takes the files of a course takes it; whoever is done with it closes it (the zip is a temporary file and is deleted).
 */
class CourseFilesOnDisk private constructor(private val path: Path, private val zip: ZipFile, private val zipEntries: Map<String, ZipEntry>) :
    AbstractMap<String, ByteArray>(), AutoCloseable {

    override val size: Int get() = zipEntries.size

    override fun containsKey(key: String) = key in zipEntries

    override fun get(key: String): ByteArray? = zipEntries[key]?.let(::read)

    override val keys: Set<String> get() = zipEntries.keys

    override val entries: Set<Map.Entry<String, ByteArray>>
        get() = object : AbstractSet<Map.Entry<String, ByteArray>>() {
            override val size: Int get() = zipEntries.size
            override fun iterator() = zipEntries.keys.iterator().let { names ->
                object : Iterator<Map.Entry<String, ByteArray>> {
                    override fun hasNext() = names.hasNext()
                    override fun next(): Map.Entry<String, ByteArray> = Lazy(names.next())
                }
            }
        }

    private inner class Lazy(override val key: String) : Map.Entry<String, ByteArray> {
        override val value: ByteArray get() = get(key)!!
    }

    private fun read(entry: ZipEntry): ByteArray =
        // Kotlin's own readBytes: InputStream.readNBytes / readAllBytes / transferTo are Java 9+ and missing on Android before API 33.
        zip.getInputStream(entry).use { it.readBytes() }

    override fun close() {
        try {
            zip.close()
        } finally {
            Files.deleteIfExists(path)
        }
    }

    companion object {
        private const val COURSE_JSON = "course.json"

        /** Opens the zip at [path], which this takes over (it is deleted on [close]); throws [IOException] for a file that is no zip. */
        fun open(path: Path): CourseFilesOnDisk {
            try {
                val zip = ZipFile(path.toFile())
                val names = zip.entries().asSequence().filter { !it.isDirectory }.associateBy { it.name.replace('\\', '/') }.filterKeys { it != COURSE_JSON }
                return CourseFilesOnDisk(path, zip, names)
            } catch (e: IOException) {
                Files.deleteIfExists(path)
                throw e
            }
        }

        /** Writes the body of [response] to a temporary file as it arrives, without holding it. */
        suspend fun download(response: HttpResponse): Path {
            val file = Files.createTempFile("polylingy-course-", ".zip")
            file.toFile().deleteOnExit()
            try {
                response.bodyAsChannel().toInputStream().use { input -> Files.newOutputStream(file).use { out -> input.copyTo(out) } }
            } catch (e: Throwable) {
                Files.deleteIfExists(file)
                throw e
            }
            return file
        }
    }
}
