package com.polylingy.client

import com.polylingy.core.content.AppVersion
import com.polylingy.core.ports.CourseRepository
import com.polylingy.core.sync.MyCourseEntry
import com.polylingy.core.sync.MyCoursesStore
import com.polylingy.core.sync.PublishedCourse
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A course of the library as the catalog lists it. */
/** [cover]: the file name of its picture (see [CoverLibrary]), null when the course has none. */
data class CatalogEntry(val id: Uuid, val name: String, val version: Int, val minAppVersion: AppVersion, val cover: String? = null)

/** The public catalog of courses: open to everyone, no account needed (D18, D23). Implemented over HTTP on desktops. */
interface CatalogApi {
    /** Every course of the library. Throws [AccountException] when the server can't be reached. */
    fun list(): List<CatalogEntry>

    /** The covers of these courses (at most [CoverLibrary.BATCH] ids); a course with none is left out. */
    fun covers(ids: List<Uuid>): Map<Uuid, CoverImage> = emptyMap()

    /** The course as published, or null when the catalog has none with this id any more. */
    fun course(id: Uuid): PublishedCourse?

    /**
     * Its own pictures and sounds; [progress] is told how much of the download is done, from 0 to 1. The map may keep the bytes on disk and
     * read a file when it is asked for; if it is [AutoCloseable] the one who is done with it closes it ([Library.install] does).
     */
    fun files(id: Uuid, progress: (Float) -> Unit = {}): Map<String, ByteArray>
}

/** The app run without a server. */
object NoCatalogApi : CatalogApi {
    private fun nope(): Nothing = throw AccountException(unreachable = true, "The server address isn't set")
    override fun list() = nope()
    override fun course(id: Uuid) = nope()
    override fun files(id: Uuid, progress: (Float) -> Unit) = nope()
}

/** What the button of a course in the library says (docs/i4-design-decisions.md, round 3 and 4). */
sealed interface LibraryAction {
    data object Add : LibraryAction

    /** The course is here at [have], the library has [LibraryRow.entry]'s newer version. */
    data class Update(val have: Int) : LibraryAction

    data object Added : LibraryAction

    /** The course was made with a newer app than this one: it can neither be added nor updated. */
    data object NeedsNewerApp : LibraryAction
}

/**
 * [updates]: courses on this device that the library has a newer version of (a course that wants a newer app is left out), with that
 * version. [gone]: courses that came from the library and are no longer in it; they stay on the device with their progress (I2).
 */
data class LibraryStatus(val updates: Map<Uuid, Int> = emptyMap(), val gone: Set<Uuid> = emptySet())

data class LibraryRow(val entry: CatalogEntry, val action: LibraryAction)

/**
 * The library for a learner: the catalog set against what is on this device, and adding and updating courses from it. A signed-in
 * learner's list of courses gets the course too, so their other devices take it (D15); a guest simply has it here.
 */
class Library(
    private val catalog: CatalogApi,
    private val courses: CourseRepository,
    private val installer: LibraryCourseInstaller,
    private val myCourses: MyCoursesStore,
    private val appVersion: AppVersion,
    private val now: () -> Instant,
) {
    /** Every course of the catalog with what can be done to it. Throws [AccountException] when the catalog can't be reached. */
    fun rows(): List<LibraryRow> = catalog.list().map { LibraryRow(it, actionFor(it)) }.sortedBy { it.entry.name.lowercase() }

    /**
     * What the library says about the courses on this device, for the icons on their tiles. Nothing when the catalog can't be reached:
     * no icon is better than an error on every start.
     */
    fun status(): LibraryStatus = try {
        val entries = catalog.list()
        LibraryStatus(
            updates = entries.filter { it.minAppVersion <= appVersion }
                .mapNotNull { e -> courses.get(e.id)?.takeIf { it.version < e.version }?.let { e.id to e.version } }.toMap(),
            gone = myCourses.all().filter { it.present && it.courseId !in entries.map { e -> e.id }.toSet() && courses.get(it.courseId) != null }.map { it.courseId }.toSet(),
        )
    } catch (e: AccountException) {
        LibraryStatus()
    }

    private fun actionFor(entry: CatalogEntry): LibraryAction {
        val have = courses.get(entry.id)
        return when {
            entry.minAppVersion > appVersion -> LibraryAction.NeedsNewerApp
            have == null -> LibraryAction.Add
            have.version < entry.version -> LibraryAction.Update(have.version)
            else -> LibraryAction.Added
        }
    }

    /**
     * Adds the course or brings it to the library's latest version; the progress of an update stays (ids stay). [progress] follows the
     * download of its files. Throws [AccountException] when the server can't be reached and [IllegalStateException] when the course is gone.
     */
    fun install(id: Uuid, progress: (Float) -> Unit = {}) {
        val published = catalog.course(id) ?: error("The course is no longer in the library")
        check(published.minAppVersion <= appVersion) { "The course needs a newer version of the app" }
        val files = catalog.files(id, progress)
        try {
            installer.install(published, files)
        } finally {
            (files as? AutoCloseable)?.close()
        }
        myCourses.put(MyCourseEntry(id, present = true, changedAt = now()))
        progress(1f)
    }

    /**
     * Takes the course off this device (its journal stays). A signed-in learner's list records the removal, or the next sync would bring
     * the course back, and it leaves their other devices too (D15).
     */
    fun remove(id: Uuid) {
        installer.remove(id)
        myCourses.put(MyCourseEntry(id, present = false, changedAt = now()))
    }
}
