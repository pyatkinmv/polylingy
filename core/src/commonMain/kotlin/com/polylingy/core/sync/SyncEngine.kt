package com.polylingy.core.sync

import com.polylingy.core.content.AppVersion
import com.polylingy.core.ports.Clock
import com.polylingy.core.ports.CourseRepository
import com.polylingy.core.ports.CourseSettingsRepository
import com.polylingy.core.ports.SETTINGS_SEED_AT
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** How a sync ended. */
sealed interface SyncOutcome {
    /** [pushed] events went to the server, [pulled] came from it, [held] of those can't be read by this app yet; [needUpdate] courses want a newer app. */
    data class Done(val pushed: Int, val pulled: Int, val held: Int, val installed: List<Uuid>, val removed: List<Uuid>, val needUpdate: List<Uuid>) : SyncOutcome

    /** The device's clock is off by [skew]; nothing was sent (D13). The user is told to set the time. */
    data class ClockOff(val serverNow: Instant, val skew: kotlin.time.Duration) : SyncOutcome

    /** The server doesn't speak this protocol; the app must be updated (or the server). */
    data class Unsupported(val serverSpeaks: List<Int>) : SyncOutcome
}

/**
 * Takes this device's journal, settings and "my courses" to the server and brings back what the server has, so that every device of
 * the learner holds the same journal and `replay()` gives the same progress on all of them (docs/server-and-sync.md, D13–D16, D19).
 *
 * A sync is safe to repeat and to interrupt: events are marked sent after the server took them and the cursor moves after a page is
 * stored, so the next sync goes on from there. A failure of the connection is the caller's to handle (the exception passes through).
 */
class SyncEngine(
    private val server: SyncServer,
    private val journal: SyncJournal,
    private val state: SyncState,
    private val myCourses: MyCoursesStore,
    private val courses: CourseRepository,
    private val settings: CourseSettingsRepository,
    private val installer: CourseInstaller,
    private val clock: Clock,
    private val appVersion: AppVersion,
    private val batch: Int = 500,
) {
    /**
     * A regular sync. Courses of the list that this device doesn't have are installed; a course it has is not replaced by a newer
     * version here (the learner chooses to update), and one taken out of the list is removed.
     */
    fun sync(): SyncOutcome = run(signIn = false)

    /**
     * The first sync after signing in (D19): the same, and first the courses on this device that the catalog knows and the list lacks
     * are added to the list; for a course in both, the server's version is taken. Journal, settings: as in [sync].
     */
    fun signIn(): SyncOutcome = run(signIn = true)

    private fun run(signIn: Boolean): SyncOutcome {
        val session = try {
            server.open(SYNC_PROTOCOL_VERSION, clock.now().instant)
        } catch (e: ClockSkewException) {
            return SyncOutcome.ClockOff(e.serverNow, e.skew)
        } catch (e: UnsupportedProtocolException) {
            return SyncOutcome.Unsupported(e.supported)
        }
        retryHeld()
        val pushed = push(session)
        val (pulled, held) = pull(session)
        val courseChanges = mergeCourses(session, signIn)
        mergeSettings(session)
        return SyncOutcome.Done(pushed, pulled, held, courseChanges.installed, courseChanges.removed, courseChanges.needUpdate)
    }

    /** Events held for being unknown may be readable now, after an update of the app. */
    private fun retryHeld() {
        val readable = journal.held().mapNotNull { raw -> raw.toEnvelopeOrNull()?.let { raw.eventId to it } }
        if (readable.isEmpty()) return
        journal.receive(readable.map { it.second })
        journal.release(readable.map { it.first })
    }

    private fun push(session: SyncSession): Int {
        var total = 0
        while (true) {
            val unsent = journal.unsent(batch)
            if (unsent.isEmpty()) return total
            val result = session.push(unsent.map(RawEvent::of))
            journal.markSent(unsent.map { it.eventId })
            total += result.accepted
        }
    }

    private fun pull(session: SyncSession): Pair<Int, Int> {
        var pulled = 0
        var held = 0
        while (true) {
            val page = session.pull(state.cursor(), batch)
            val readable = mutableListOf<com.polylingy.core.journal.EventEnvelope>()
            val unreadable = mutableListOf<RawEvent>()
            for (event in page.events) event.raw.toEnvelopeOrNull()?.let(readable::add) ?: unreadable.add(event.raw)
            pulled += journal.receive(readable)
            if (unreadable.isNotEmpty()) { journal.hold(unreadable); held += unreadable.size }
            state.saveCursor(page.lastSeq)
            if (!page.more) return pulled to held
        }
    }

    private class CourseChanges(val installed: MutableList<Uuid> = mutableListOf(), val removed: MutableList<Uuid> = mutableListOf(), val needUpdate: MutableList<Uuid> = mutableListOf())

    private fun mergeCourses(session: SyncSession, signIn: Boolean): CourseChanges {
        val changes = CourseChanges()
        val now = clock.now().instant
        val server = session.myCourses().associateBy { it.courseId }
        val local = myCourses.all().associateBy { it.courseId }.toMutableMap()

        if (signIn) {
            for (course in courses.all()) {
                if (course.id in server || course.id in local || session.course(course.id) == null) continue
                val entry = MyCourseEntry(course.id, present = true, changedAt = now)
                myCourses.put(entry)
                local[course.id] = entry
            }
        }

        for (id in server.keys + local.keys) {
            val theirs = server[id]
            val mine = local[id]
            val winner = when {
                theirs == null -> mine!!
                mine == null -> theirs
                mine.changedAt > theirs.changedAt -> mine
                else -> theirs
            }
            if (winner != theirs) session.putMyCourse(winner)
            if (winner != mine) myCourses.put(winner)

            val have = courses.get(id)
            when {
                !winner.present -> if (have != null) { installer.remove(id); changes.removed += id }
                have == null -> install(session, id, changes)
                signIn && theirs != null && theirs.present -> {
                    val published = session.course(id)
                    if (published != null && published.version > have.version) install(session, id, changes, published)
                }
            }
        }
        return changes
    }

    private fun install(session: SyncSession, id: Uuid, changes: CourseChanges, known: PublishedCourse? = null) {
        val published = known ?: session.course(id) ?: return
        if (published.minAppVersion > appVersion) { changes.needUpdate += id; return }
        val files = session.courseFiles(id)
        try {
            installer.install(published, files)
        } finally {
            (files as? AutoCloseable)?.close()
        }
        changes.installed += id
    }

    private fun mergeSettings(session: SyncSession) {
        val server = session.settings().associateBy { it.courseId }
        val listed = myCourses.all().filter { it.present }.map { it.courseId }.toSet()
        for (id in listed) {
            if (courses.get(id) == null) continue
            val theirs = server[id]
            val mineRules = settings.get(id)
            val mineAt = settings.updatedAt(id)?.takeIf { it != SETTINGS_SEED_AT }   // seeded defaults are no choice of the learner
            when {
                theirs == null && mineRules != null && mineAt != null -> session.putSettings(SettingsEntry(id, mineRules, mineAt))
                theirs != null && (mineAt == null || theirs.updatedAt > mineAt) -> settings.save(id, theirs.rules, theirs.updatedAt)
                theirs != null && mineRules != null && mineAt != null && mineAt > theirs.updatedAt -> session.putSettings(SettingsEntry(id, mineRules, mineAt))
            }
        }
    }
}
