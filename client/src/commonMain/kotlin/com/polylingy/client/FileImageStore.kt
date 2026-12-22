package com.polylingy.client

import io.github.oshai.kotlinlogging.KotlinLogging
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger {}

/**
 * The pictures of every course, kept locally so courses work offline: `<dir>/<courseId>/images/…` for files from the
 * course archive, `<dir>/<courseId>/remote/<hash>` for pictures downloaded from a URL.
 */
class FileImageStore(private val dir: Path, private val files: FileSystem = systemFileSystem) : ImageStore {
    override fun put(courseId: Uuid, src: String, bytes: ByteArray) {
        val file = file(courseId, src)
        files.createDirectories(file.parent!!)
        files.write(file) { write(bytes) }
    }

    override fun get(courseId: Uuid, src: String): ByteArray? = file(courseId, src).takeIf { files.exists(it) }?.let { files.read(it) { readByteArray() } }

    override fun deleteCourse(courseId: Uuid) {
        val courseDir = dir / courseId.toString()
        if (files.exists(courseDir)) {
            files.deleteRecursively(courseDir)
            log.info { "Deleted pictures of course $courseId" }
        }
    }

    /** [src] has been checked on import: an `https://` URL or a relative path without `..`. */
    private fun file(courseId: Uuid, src: String): Path {
        val courseDir = dir / courseId.toString()
        return if (src.startsWith("https://")) courseDir / "remote" / src.encodeUtf8().sha256().hex() else courseDir / src.toPath()
    }
}
