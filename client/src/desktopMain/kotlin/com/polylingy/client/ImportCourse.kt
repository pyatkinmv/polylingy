package com.polylingy.client

import com.polylingy.core.content.CourseFormatException
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.CourseService
import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.ports.Clock
import kotlinx.datetime.TimeZone
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.PrintStream
import kotlin.system.exitProcess
import kotlin.uuid.Uuid

/**
 * `./gradlew :client:importCourse -Pcourse=path/to/course.zip [-Pdelete=id1,id2] [-Pupdate=courseId]`: imports a course file into the real
 * database (`<Documents>/polylingy`) exactly as the Import button does; the courses with the ids of `-Pdelete` are
 * removed first, with their pictures and sounds. With `-Pupdate` the file replaces the content of the course with that id,
 * keeping its progress, as "Update from file…" does (the file must carry the same course id and a higher version).
 * Close the app first: the database is one file.
 * For whoever makes a course with Claude and wants it in the app without the file dialog.
 */
object ImportCourse {
    private const val DELETE = "--delete="
    private const val UPDATE = "--update="
    private val clock = Clock { ZonedInstant(kotlin.time.Clock.System.now(), TimeZone.currentSystemDefault()) }

    @JvmStatic
    fun main(args: Array<String>) {
        exitProcess(run(args.toList(), DesktopStorage.defaultDataDir().toFile(), PrintStream(FileOutputStream(FileDescriptor.out), true, Charsets.UTF_8)))
    }

    /** Imports the files in [paths] into the data folder [dataDir]; prints the outcome; 0 when all of them were imported. */
    fun run(args: List<String>, dataDir: File, out: PrintStream): Int {
        val delete = args.filter { it.startsWith(DELETE) }.flatMap { it.removePrefix(DELETE).split(",") }.filter { it.isNotBlank() }
        val update = args.firstOrNull { it.startsWith(UPDATE) }?.removePrefix(UPDATE)?.takeIf { it.isNotBlank() }?.let { Uuid.parse(it) }
        val paths = args.filterNot { it.startsWith(DELETE) || it.startsWith(UPDATE) }
        if (paths.isEmpty()) {
            out.println("Usage: ./gradlew :client:importCourse -Pcourse=path/to/course.zip [-Pdelete=id1,id2]")
            return 2
        }
        val storage = DesktopStorage.open(dataDir.toPath())
        try {
            val appVersion = AppVersion.parse(requireNotNull(System.getProperty("polylingy.appVersion")) { "Run this through Gradle (:client:importCourse): it tells the version of the app" })
            val service = CourseService(storage.courses, storage.courseSettings, clock, appVersion)
            val library = CourseLibrary(storage.courses, service, FileImageStore(dataDir.toPath().resolve("images")), HttpImageFetcher(), CourseArchive, clock)
            for (id in delete) {
                library.delete(Uuid.parse(id))
                out.println("removed course $id")
            }
            var failed = 0
            for (path in paths) {
                val file = File(path)
                if (!file.isFile) {
                    out.println("$path: no such file")
                    failed++
                    continue
                }
                try {
                    val (course, warnings) = if (update != null) library.update(update, file.name, file.readBytes()) else library.import(file.name, file.readBytes())
                    out.println("$path: ${if (update != null) "updated" else "imported"} \"${course.name}\" (${course.id}), version ${course.version}, ${course.allTopics.size} topics")
                    warnings.forEach { out.println("  warning: $it") }
                } catch (e: CourseFormatException) {
                    out.println("$path: ${e.problems.size} problem(s)")
                    e.problems.forEach { out.println("  $it") }
                    failed++
                } catch (e: com.polylingy.core.content.CourseUpdateException) {
                    out.println("$path: not updated: ${e.message}")
                    failed++
                }
            }
            return if (failed == 0) 0 else 1
        } finally {
            storage.close()
        }
    }
}
