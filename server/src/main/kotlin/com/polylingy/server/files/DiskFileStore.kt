package com.polylingy.server.files

import com.polylingy.server.files.api.FileStore
import com.polylingy.server.files.api.StoredFile
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** [FileStore] on a folder (`polylingy.files.dir`) when no bucket is set: tests and a run from the sources. A file is written whole and then moved into place, so a reader never sees half of it. */
@Component
@ConditionalOnExpression("'\${polylingy.files.bucket:}'.isEmpty()")
class DiskFileStore(@Value("\${polylingy.files.dir:./data/files}") dir: String) : FileStore {
    private val root: Path = Path.of(dir).toAbsolutePath().normalize()

    private fun path(key: String): Path {
        val path = root.resolve(key).normalize()
        require(path.startsWith(root) && key.isNotEmpty()) { "Not a file key: $key" }
        return path
    }

    override fun put(key: String, bytes: ByteArray) {
        val target = path(key)
        Files.createDirectories(target.parent)
        val temp = Files.createTempFile(target.parent, "upload", ".tmp")
        try {
            Files.write(temp, bytes)
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    override fun put(key: String, file: Path) {
        val target = path(key)
        Files.createDirectories(target.parent)
        val temp = Files.createTempFile(target.parent, "upload", ".tmp")
        try {
            Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING)
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    override fun get(key: String): ByteArray? = path(key).takeIf(Files::isRegularFile)?.let(Files::readAllBytes)

    override fun open(key: String): StoredFile? =
        path(key).takeIf(Files::isRegularFile)?.let { StoredFile(Files.size(it), Files.newInputStream(it)) }

    override fun exists(key: String) = Files.isRegularFile(path(key))
}
