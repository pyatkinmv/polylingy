package com.polylingy.server

import com.polylingy.server.catalog.CatalogService
import com.polylingy.server.catalog.TempArchiveSweeper
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TempArchiveSweeperTest {
    private val dir = Files.createTempDirectory("sweep-test")

    private fun file(name: String, age: Duration) = Files.createFile(dir.resolve(name)).also { Files.setLastModifiedTime(it, FileTime.from(Instant.now().minus(age))) }

    @Test fun oldTemporaryArchivesGoYoungOnesAndOtherFilesStay() {
        val old = file(CatalogService.TEMP_PREFIX + "1" + CatalogService.TEMP_SUFFIX, Duration.ofHours(2))
        val young = file(CatalogService.TEMP_PREFIX + "2" + CatalogService.TEMP_SUFFIX, Duration.ofSeconds(30))
        val other = file("something-else.zip", Duration.ofHours(2))
        assertEquals(1, TempArchiveSweeper().sweep(dir, Duration.ofMinutes(10)))
        assertFalse(Files.exists(old))
        assertTrue(Files.exists(young))
        assertTrue(Files.exists(other))
    }
}
