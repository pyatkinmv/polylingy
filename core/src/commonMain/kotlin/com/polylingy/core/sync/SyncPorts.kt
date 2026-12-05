package com.polylingy.core.sync

import com.polylingy.core.journal.EventEnvelope
import com.polylingy.core.ports.EventLog
import kotlin.uuid.Uuid

/**
 * The journal as sync needs it: besides appending, which events the server has not got yet and taking in events that came from it.
 * Implemented outside the core (SQLite on clients).
 */
interface SyncJournal : EventLog {
    /** Events written here that the server is not known to have, oldest first, at most [limit]. */
    fun unsent(limit: Int): List<EventEnvelope>

    /** The server has these events (it took them or had them): they are not sent again. */
    fun markSent(ids: Collection<Uuid>)

    /** Appends the events this journal doesn't have (by `eventId`), marked as sent; returns how many were new. */
    fun receive(events: List<EventEnvelope>): Int

    /** Events from the server this app can't read (a newer type or schema): kept as they came, not replayed, not lost. */
    fun held(): List<RawEvent>

    /** Keeps [events] that can't be read yet; one with an `eventId` already held is not kept twice. */
    fun hold(events: List<RawEvent>)

    /** Stops holding the events with these ids (they were read after an update, or taken in). */
    fun release(ids: Collection<Uuid>)
}

/** What a device remembers between syncs: where it got to in the server's journal. */
interface SyncState {
    /** The `seq` of the last server event taken in; 0 before the first sync. */
    fun cursor(): Long
    fun saveCursor(seq: Long)
}

/** "My courses" on this device (D15): the same rows as on the server, each with the moment of its last change. */
interface MyCoursesStore {
    fun all(): List<MyCourseEntry>
    fun put(entry: MyCourseEntry)
}

/** Puts courses on the device and takes them off; implemented over the course library of the app. */
interface CourseInstaller {
    /**
     * Installs [course] (a course the device doesn't have, or a newer version of one it has), its progress is kept: ids stay.
     * [files] are its own pictures and sounds by `src` (empty when it has none).
     */
    fun install(course: PublishedCourse, files: Map<String, ByteArray>)

    /** Removes the local copy of a course the learner took out of their list; the journal is not touched. */
    fun remove(courseId: Uuid)
}
