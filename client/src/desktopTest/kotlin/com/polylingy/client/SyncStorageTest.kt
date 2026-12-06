package com.polylingy.client

import com.polylingy.core.journal.AnswerSubmitted
import com.polylingy.core.journal.EventEnvelope
import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.sync.MyCourseEntry
import com.polylingy.core.sync.RawEvent
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What sync needs of the SQLite storage: which events the server has, where the device got to, held events, the list of courses. */
class SyncStorageTest {
    private val storage = DesktopStorage.inMemory()
    private val at = ZonedInstant(Instant.parse("2026-12-01T10:00:00Z"), TimeZone.UTC)

    private fun event(id: Uuid = Uuid.random()) = EventEnvelope(
        id, storage.deviceId, at, event = AnswerSubmitted(Uuid.random(), Uuid.random(), Uuid.random(), 1, com.polylingy.content.Response.Blanks(listOf("x")), listOf(com.polylingy.content.ItemResult.CORRECT)),
    )

    @Test fun anEventWrittenHereIsUnsentUntilMarked() {
        val a = event(); val b = event()
        storage.journal.append(a); storage.journal.append(b)
        assertEquals(listOf(a.eventId, b.eventId), storage.journal.unsent(10).map { it.eventId })
        assertEquals(listOf(a.eventId), storage.journal.unsent(1).map { it.eventId })
        storage.journal.markSent(listOf(a.eventId))
        assertEquals(listOf(b.eventId), storage.journal.unsent(10).map { it.eventId })
    }

    @Test fun eventsFromTheServerAreTakenInOnceAndCountAsSent() {
        val cache = event(); storage.journal.append(cache)
        storage.journal.all() // reads the journal into memory: later events must reach it too
        val fromServer = event()
        assertEquals(1, storage.journal.receive(listOf(fromServer, cache)), "the one that was here is not new")
        assertEquals(0, storage.journal.receive(listOf(fromServer)))
        assertEquals(setOf(cache.eventId, fromServer.eventId), storage.journal.all().map { it.eventId }.toSet())
        assertEquals(listOf(cache.eventId), storage.journal.unsent(10).map { it.eventId }, "what came from the server is not sent back")
    }

    @Test fun receivingWithoutReadingTheJournalFirstSkipsKnownEventsToo() {
        val known = event(); storage.journal.append(known)
        assertEquals(0, storage.journal.receive(listOf(known)))
        assertEquals(1, storage.journal.all().size)
    }

    @Test fun anEventTheAppCantReadIsHeldAsItCameAndReleasedOnce() {
        val raw = RawEvent.of(event())
        storage.journal.hold(listOf(raw)); storage.journal.hold(listOf(raw))
        assertEquals(listOf(raw), storage.journal.held())
        storage.journal.release(listOf(raw.eventId))
        assertTrue(storage.journal.held().isEmpty())
    }

    @Test fun theCursorAndTheListOfCoursesAreKept() {
        assertEquals(0L, storage.syncState.cursor())
        storage.syncState.saveCursor(42)
        assertEquals(42L, storage.syncState.cursor())
        val id = Uuid.random()
        storage.myCourses.put(MyCourseEntry(id, true, at.instant))
        storage.myCourses.put(MyCourseEntry(id, false, at.instant + kotlin.time.Duration.parse("1h")))
        assertEquals(listOf(MyCourseEntry(id, false, at.instant + kotlin.time.Duration.parse("1h"))), storage.myCourses.all())
    }

    @Test fun wipingClearsWhatTheLearnerOwnsAndKeepsTheDeviceAndTheWindow() {
        val id = storage.deviceId
        val sent = event(); storage.journal.append(sent); storage.journal.markSent(listOf(sent.eventId))
        storage.journal.append(event())
        storage.syncState.saveCursor(9)
        storage.journal.hold(listOf(RawEvent.of(event())))
        storage.myCourses.put(MyCourseEntry(Uuid.random(), true, at.instant))
        storage.saveSetting("account_token", "t"); storage.saveSetting("window", "1,2,3,4,0")
        assertEquals(1, storage.unsentCount())
        storage.wipe()
        assertEquals(0L, storage.syncState.cursor())
        assertTrue(storage.myCourses.all().isEmpty() && storage.journal.held().isEmpty() && storage.journal.all().isEmpty())
        assertEquals(0, storage.unsentCount())
        assertNull(storage.setting("account_token"))
        assertEquals("1,2,3,4,0", storage.setting("window"))
        assertEquals(id, storage.deviceId)
    }
}
