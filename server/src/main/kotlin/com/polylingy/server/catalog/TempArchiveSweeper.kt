package com.polylingy.server.catalog

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import kotlin.io.path.name

/**
 * A publication writes its archive to a temporary file and deletes it at the end. A process killed in between (out of memory, a restart) leaves the file,
 * and a restart keeps the container's disk: so at start the old ones are removed. Files younger than [maxAge] are left (another publication may be running).
 */
@Component
class TempArchiveSweeper {
    private val log = LoggerFactory.getLogger(javaClass)

    init {
        sweep(Path.of(System.getProperty("java.io.tmpdir")), Duration.ofMinutes(10))
    }

    fun sweep(dir: Path, maxAge: Duration): Int {
        val limit = Instant.now().minus(maxAge)
        val old = Files.list(dir).use { list ->
            list.filter { it.name.startsWith(CatalogService.TEMP_PREFIX) && it.name.endsWith(CatalogService.TEMP_SUFFIX) }
                .filter { Files.isRegularFile(it) && Files.getLastModifiedTime(it).toInstant().isBefore(limit) }.toList()
        }
        old.forEach { Files.deleteIfExists(it) }
        if (old.isNotEmpty()) log.info("Removed {} temporary archive(s) a stopped publication left", old.size)
        return old.size
    }
}
