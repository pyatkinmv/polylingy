package com.polylingy.client

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.openZip
import kotlin.uuid.Uuid

/**
 * The pictures and sounds of a downloaded course, left in the zip on the disk: the names are known at once, the bytes of a file are read when it is
 * asked for (`files[name]`) and let go of after use. A course of 400 MB is then never in memory, only the file being stored. It is a plain read-only
 * `Map`, so everything that takes the files of a course takes it; whoever is done with it closes it (the zip is a temporary file and is deleted).
 */
class CourseFilesOnDisk private constructor(
    private val path: Path,
    private val disk: FileSystem,
    private val zip: FileSystem,
    private val zipEntries: Map<String, Path>,
) : AbstractMap<String, ByteArray>(), AutoCloseable {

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

    private fun read(entry: Path): ByteArray = zip.read(entry) { readByteArray() }

    override fun close() {
        try {
            zip.close()
        } finally {
            disk.delete(path, mustExist = false)
        }
    }

    companion object {
        private const val COURSE_JSON = "course.json"

        /** Opens the zip at [path], which this takes over (it is deleted on [close]); throws [IOException] for a file that is no zip. */
        fun open(path: Path, disk: FileSystem = systemFileSystem): CourseFilesOnDisk {
            try {
                val zip = disk.openZip(path)
                val names = zip.listRecursively("/".toPath()).filter { zip.metadataOrNull(it)?.isRegularFile == true }
                    .associateBy { it.toString().replace('\\', '/').removePrefix("/") }.filterKeys { it != COURSE_JSON }
                return CourseFilesOnDisk(path, disk, zip, names)
            } catch (e: IOException) {
                disk.delete(path, mustExist = false)
                throw e
            }
        }

        /** Writes the body of [response] to a temporary file as it arrives, without holding it. */
        suspend fun download(response: HttpResponse, disk: FileSystem = systemFileSystem): Path {
            val file = systemTempDir / "polylingy-course-${Uuid.random()}.zip"
            try {
                val channel = response.bodyAsChannel()
                disk.sink(file).buffer().use { out ->
                    val chunk = ByteArray(64 * 1024)
                    while (true) {
                        val n = channel.readAvailable(chunk)
                        if (n < 0) break
                        out.write(chunk, 0, n)
                    }
                }
            } catch (e: Throwable) {
                disk.delete(file, mustExist = false)
                throw e
            }
            return file
        }
    }
}
