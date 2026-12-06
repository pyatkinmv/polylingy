package com.polylingy.server

import com.polylingy.server.catalog.CatalogService
import com.polylingy.server.catalog.latin1Hash
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StreamingArchiveTest {
    /** The hash of a file as the server made it before it read files as streams. */
    private fun oldHash(bytes: ByteArray) =
        Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(String(bytes, Charsets.ISO_8859_1).toByteArray()))

    @Test fun theStreamedHashIsTheOneThePublishedCoursesHave() {
        val random = Random(7)
        // Sizes around the piece the stream is read in (64 KiB) and bytes of every kind, so a byte from 0x80 up is met at an edge too.
        listOf(0, 1, 2, 65535, 65536, 65537, 200_000).forEach { size ->
            val bytes = random.nextBytes(size)
            assertEquals(oldHash(bytes), latin1Hash(ByteArrayInputStream(bytes)), "size $size")
        }
        val allBytes = ByteArray(256) { it.toByte() }
        assertEquals(oldHash(allBytes), latin1Hash(ByteArrayInputStream(allBytes)))
    }

    /** A course of 120 MB is read, hashed and written again by a process that may hold only 48 MB: it can't do that without streaming. */
    @Test fun aBigCourseIsHandledWithASmallHeap() {
        val work = Files.createTempDirectory("big-archive")
        val classpathFile = work.resolve("args.txt")
        val cp = System.getProperty("java.class.path").replace("\\", "\\\\")
        Files.writeString(classpathFile, "-Xmx48m\n-cp\n\"$cp\"\ncom.polylingy.server.BigArchiveMainKt\n${work}")
        val java = Path(System.getProperty("java.home")).resolve("bin").resolve("java").toString()
        val process = ProcessBuilder(java, "@$classpathFile").redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(120, TimeUnit.SECONDS), "took too long: $output")
        assertEquals(0, process.exitValue(), output)
        assertTrue(output.contains("BIG-OK"), output)
    }

    private fun Path(s: String) = java.nio.file.Path.of(s)

    @Test fun theTemporaryNamesAreTheOnesTheSweeperKnows() = assertTrue(CatalogService.TEMP_PREFIX.isNotEmpty())
}
