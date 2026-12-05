package com.polylingy.client

import com.polylingy.core.content.AppVersion
import com.polylingy.core.ports.CourseRepository
import com.polylingy.core.sync.MyCourseEntry
import com.polylingy.core.sync.MyCoursesStore
import com.polylingy.core.sync.PublishedCourse
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A course of the library as the catalog lists it. */
data class CatalogEntry(val id: Uuid, val name: String, val version: Int, val minAppVersion: AppVersion)

/** The public catalog of courses: open to everyone, no account needed (D18, D23). Implemented over HTTP on desktops. */
interface CatalogApi {
    /** Every course of the library. Throws [AccountException] when the server can't be reached. */
    fun list(): List<CatalogEntry>

    /** The course as published, or null when the catalog has none with this id any more. */
    fun course(id: Uuid): PublishedCourse?

    /** Its own pictures and sounds; [progress] is told how much of the download is done, from 0 to 1. */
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
    private val signedIn: () -> Boolean,
    private val now: () -> Instant,
) {
    /** Every course of the catalog with what can be done to it. Throws [AccountException] when the catalog can't be reached. */
    fun rows(): List<LibraryRow> = catalog.list().map { LibraryRow(it, actionFor(it)) }.sortedBy { it.entry.name.lowercase() }

    /**
     * Courses on this device that the library has a newer version of, with that version (for the icon on their tiles). Empty when the
     * catalog can't be reached: no icon is better than an error on every start. A course that wants a newer app is left out.
     */
    fun updates(): Map<Uuid, Int> = try {
        catalog.list().filter { it.minAppVersion <= appVersion }
            .mapNotNull { e -> courses.get(e.id)?.takeIf { it.version < e.version }?.let { e.id to e.version } }.toMap()
    } catch (e: AccountException) {
        emptyMap()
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
        installer.install(published, files)
        if (signedIn()) myCourses.put(MyCourseEntry(id, present = true, changedAt = now()))
        progress(1f)
    }

    /**
     * Takes the course off this device (its journal stays). A signed-in learner's list records the removal, or the next sync would bring
     * the course back, and it leaves their other devices too (D15).
     */
    fun remove(id: Uuid) {
        installer.remove(id)
        if (signedIn()) myCourses.put(MyCourseEntry(id, present = false, changedAt = now()))
    }
}
