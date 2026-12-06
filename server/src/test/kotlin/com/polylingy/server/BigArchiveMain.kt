package com.polylingy.server

import com.polylingy.server.catalog.CourseArchive
import com.polylingy.server.catalog.latin1Hash
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.system.exitProcess

/** Run by [StreamingArchiveTest] in a process with a small heap: makes a course of 120 MB on disk, opens it, hashes every file and writes it again. */
fun main(args: Array<String>) {
    val dir = Path.of(args[0])
    val source = dir.resolve("big.zip")
    val random = Random(1)
    ZipOutputStream(Files.newOutputStream(source).buffered()).use { zip ->
        zip.putNextEntry(ZipEntry("course.json")); zip.write("""{"id":"00000000-0000-0000-0000-000000000001","name":"Big","topics":[]}""".toByteArray()); zip.closeEntry()
        repeat(6) { n ->
            zip.putNextEntry(ZipEntry("audio/part$n.bin"))
            val piece = ByteArray(1024 * 1024)
            repeat(20) { random.nextBytes(piece); zip.write(piece) }
            zip.closeEntry()
        }
    }
    CourseArchive.open(source)!!.use { archive ->
        var hashes = 0
        archive.forEachFile { _, bytes -> latin1Hash(bytes); hashes++ }
        val target = dir.resolve("again.zip")
        Files.newOutputStream(target).buffered().use { archive.writeZip(it, archive.json) }
        if (hashes != 6 || Files.size(target) < 100L * 1024 * 1024) { println("WRONG: $hashes files, ${Files.size(target)} bytes"); exitProcess(2) }
    }
    println("BIG-OK")
}
