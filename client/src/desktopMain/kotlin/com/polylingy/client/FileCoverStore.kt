package com.polylingy.client

import java.nio.file.Files
import java.nio.file.Path

/** The covers of the library in a folder of the data directory, one file per picture, named by the hash of its content. */
class FileCoverStore(private val dir: Path) : CoverStore {
    // A name comes from the server: only what a hash and an extension look like becomes a path.
    private fun path(name: String): Path? = if (SAFE.matches(name)) dir.resolve(name) else null

    override fun has(name: String) = path(name)?.let(Files::isRegularFile) ?: false

    override fun get(name: String): ByteArray? = path(name)?.takeIf(Files::isRegularFile)?.let(Files::readAllBytes)

    override fun put(name: String, bytes: ByteArray) {
        val target = path(name) ?: return
        Files.createDirectories(dir)
        // Written aside and moved, so a killed app never leaves half a picture under a good name.
        val temp = Files.createTempFile(dir, "cover-", ".tmp")
        try {
            Files.write(temp, bytes)
            Files.move(temp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private companion object {
        val SAFE = Regex("[0-9a-f]{64}[.](png|jpg|jpeg|webp)")
    }
}
