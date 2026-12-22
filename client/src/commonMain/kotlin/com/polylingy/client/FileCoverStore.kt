package com.polylingy.client

import okio.FileSystem
import okio.Path
import kotlin.uuid.Uuid

/** The covers of the library in a folder of the data directory, one file per picture, named by the hash of its content. */
class FileCoverStore(private val dir: Path, private val files: FileSystem = systemFileSystem) : CoverStore {
    // A name comes from the server: only what a hash and an extension look like becomes a path.
    private fun path(name: String): Path? = if (SAFE.matches(name)) dir / name else null

    override fun has(name: String) = path(name)?.let(::isFile) ?: false

    override fun get(name: String): ByteArray? = path(name)?.takeIf(::isFile)?.let { files.read(it) { readByteArray() } }

    override fun put(name: String, bytes: ByteArray) {
        val target = path(name) ?: return
        files.createDirectories(dir)
        // Written aside and moved, so a killed app never leaves half a picture under a good name.
        val temp = dir / "cover-${Uuid.random()}.tmp"
        try {
            files.write(temp) { write(bytes) }
            files.atomicMove(temp, target)
        } finally {
            files.delete(temp, mustExist = false)
        }
    }

    private fun isFile(path: Path) = files.metadataOrNull(path)?.isRegularFile == true

    private companion object {
        val SAFE = Regex("[0-9a-f]{64}[.](png|jpg|jpeg|webp)")
    }
}
