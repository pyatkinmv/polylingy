package com.polylingy.core.sync

import com.polylingy.core.Moscow
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.PickerSpec
import com.polylingy.core.content.Preset
import com.polylingy.core.content.RulesSpec
import com.polylingy.core.course
import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.ports.SETTINGS_SEED_AT
import com.polylingy.core.topic
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid


/** Journal, settings, "my courses": what every server must do, whichever it is (docs/server-and-sync.md, D13–D16, D33). */
abstract class SyncContractTest : SyncContractSupport() {
    @Test fun s01TwoDevicesAnswerOfflineAndEndWithTheSameJournalAndProgress() {
        val laptop = device()
        val phone = device()
        laptop.respond(course, topic, false, t(10))
        phone.respond(course, topic, true, ZonedInstant(t(10).instant + 2.minutes, Moscow))
        laptop.respond(course, topic, true, ZonedInstant(t(10).instant + 5.minutes, Moscow))

        laptop.ok(); phone.ok(); laptop.ok()

        val laptopIds = laptop.journal.all().map { it.eventId }.toSet()
        assertEquals(3, laptopIds.size)
        assertEquals(laptopIds, phone.journal.all().map { it.eventId }.toSet())
        assertEquals(laptop.state(course, topic), phone.state(course, topic), "the same events, the same progress")
    }

    @Test fun s02SendingTheSameEventsAgainAddsNothing() {
        val laptop = device()
        val event = laptop.respond(course, topic, true, t(10))
        val session = server.open(SYNC_PROTOCOL_VERSION, serverNow())
        session.push(listOf(RawEvent.of(event)))   // the connection broke after the server took it: the laptop doesn't know

        val outcome = laptop.ok()
        assertEquals(0, outcome.pushed, "the server had it already")
        assertEquals(1, stored().size)
        assertEquals(PushResult(0, 1), session.push(listOf(RawEvent.of(event))))
        assertEquals(emptyList(), laptop.journal.unsent(10), "marked as sent")
        laptop.ok()
        assertEquals(1, stored().size)
        assertEquals(1, laptop.journal.all().size, "its own event coming back is not a second one")
    }

    @Test fun s03AClockOffByMoreThanFiveMinutesStopsTheSync() {
        val phone = device(hour = 13)            // an hour ahead of the server
        phone.respond(course, topic, true, t(13))
        val outcome = phone.engine.sync()
        val off = assertIs<SyncOutcome.ClockOff>(outcome)
        assertTrue((off.serverNow - serverNow()).absoluteValue < 1.minutes, "the server tells its own time")
        assertEquals(0, stored().size, "nothing was sent")
        assertEquals(1, phone.journal.unsent(10).size)

        phone.clock.now = t(12)             // the user set the time right
        assertEquals(1, phone.ok().pushed)

        val near = Device(server, ZonedInstant(serverNow() + 4.minutes, TimeZone.UTC))
        assertIs<SyncOutcome.Done>(near.engine.sync(), "four minutes is within the limit")
    }

    @Test fun s04SettingsTheLastChangeWinsWhicheverDeviceSyncsFirst() {
        for (laptopSyncsFirst in listOf(true, false)) {
            val srv = newServer()
            val laptop = Device(srv, t(12)).also { it.add(course, t(9).instant) }
            val phone = Device(srv, t(12)).also { it.add(course, t(9).instant) }
            laptop.settings.save(course.id, RulesSpec(Preset.QUICK).resolved(), t(10).instant)
            phone.settings.save(course.id, RulesSpec(Preset.SM2).resolved(), t(11).instant)   // changed later, though the phone's clock is the one that is behind in sync order
            val (first, second) = if (laptopSyncsFirst) laptop to phone else phone to laptop
            first.engine.sync(); second.engine.sync(); first.engine.sync()
            assertEquals(RulesSpec(Preset.SM2).resolved(), laptop.settings.get(course.id), "laptop first: $laptopSyncsFirst")
            assertEquals(RulesSpec(Preset.SM2).resolved(), phone.settings.get(course.id))
            assertEquals(t(11).instant, laptop.settings.updatedAt(course.id))
        }
    }

    @Test fun s04bSettingsGivenWhenACourseIsAddedAreNoChoiceOfTheLearner() {
        val srv = newServer()
        val laptop = Device(srv, t(12)).also { it.add(course, t(9).instant) }
        val phone = Device(srv, t(12)).also { it.add(course, t(9).instant) }
        laptop.settings.save(course.id, RulesSpec(Preset.QUICK).resolved(), t(10).instant)
        phone.settings.save(course.id, RulesSpec(Preset.SM2).resolved(), SETTINGS_SEED_AT)   // the defaults the phone gave the course when it was added
        phone.engine.sync()
        assertTrue(srv.open(SYNC_PROTOCOL_VERSION, t(12).instant).settings().isEmpty(), "defaults alone are not sent as if they were a choice")
        laptop.engine.sync(); phone.engine.sync()
        assertEquals(RulesSpec(Preset.QUICK).resolved(), phone.settings.get(course.id), "the learner's choice from the other device wins")
        assertEquals(t(10).instant, phone.settings.updatedAt(course.id))
    }

    @Test fun s14AnInterruptedFirstSyncGoesOnFromWhereItStopped() {
        val big = Device(server, t(12), batch = 100).also { it.add(course, t(9).instant) }
        repeat(450) { big.respond(course, topic, it % 2 == 0, ZonedInstant(t(10).instant + it.minutes, Moscow)) }

        server.failAfter = 2                       // two pushes, then the connection is lost
        assertFailsWith<FlakyServer.ConnectionLost> { big.engine.sync() }
        assertEquals(200, stored().size)
        assertEquals(250, big.journal.unsent(1000).size, "what the server took is marked, the rest waits")

        server.failAfter = null
        assertEquals(250, big.ok().pushed)
        assertEquals(450, stored().size, "no duplicates")

        val fresh = Device(server, t(12), batch = 100)
        server.failAfter = 3                       // a new device: pulls a few pages, then the connection is lost
        assertFailsWith<FlakyServer.ConnectionLost> { fresh.engine.sync() }
        val partway = fresh.journal.all().size
        assertTrue(partway in 1..449, "$partway")
        server.failAfter = null
        fresh.ok()
        assertEquals(450, fresh.journal.all().size)
        assertEquals(450, fresh.journal.all().map { it.eventId }.toSet().size)
    }

    @Test fun s15AnEventThisAppDoesNotKnowPassesThroughUnchanged() {
        val newer = """{"eventId":"${Uuid.random()}","deviceId":"${Uuid.random()}","occurredAt":"2026-12-03T10:00:00+03:00[Europe/Moscow]","schemaVersion":9,"event":{"type":"WordStarred","courseId":"${course.id}","word":"burn"}}"""
        val raw = RawEvent.parse(newer)
        assertEquals("WordStarred", raw.eventType)
        assertEquals(course.id, raw.courseId)
        server.open(SYNC_PROTOCOL_VERSION, serverNow()).push(listOf(raw))

        val laptop = device()
        laptop.respond(course, topic, true, t(11))
        val outcome = laptop.ok()
        assertEquals(1, outcome.held)
        assertEquals(1, laptop.journal.all().size, "not replayed")
        assertEquals(listOf(newer), laptop.journal.held().map { it.json }, "kept as it came")
        assertEquals(newer, stored().first().raw.json, "the server kept it as it came")
        laptop.ok()
        assertEquals(1, laptop.journal.held().size, "held once")
    }

    @Test fun anEventHeldForBeingUnknownIsTakenInWhenTheAppCanReadIt() {
        val laptop = device()
        val event = laptop.respond(course, topic, true, t(11))
        val raw = RawEvent.of(event)
        val other = Device(server, t(12))
        other.journal.hold(listOf(raw))                     // held earlier, now this app can read it
        other.add(course, t(9).instant)
        other.ok()
        assertEquals(listOf(event.eventId), other.journal.all().map { it.eventId })
        assertEquals(emptyList(), other.journal.held())
    }

    @Test fun anUnsupportedProtocolIsReported() {
        val outcome = assertIs<SyncOutcome.Unsupported>(
            runCatching { server.open(2, serverNow()) }.exceptionOrNull()?.let { SyncOutcome.Unsupported((it as UnsupportedProtocolException).supported) },
        )
        assertEquals(listOf(1), outcome.serverSpeaks)
    }

    @Test fun t7ALongJournalSyncsInPages() {
        val big = Device(server, t(12), batch = 500).also { it.add(course, t(9).instant) }
        repeat(30_000) { big.respond(course, topic, true, ZonedInstant(Instant.fromEpochSeconds(1_700_000_000L + it), TimeZone.UTC)) }
        assertEquals(30_000, big.ok().pushed)
        val fresh = Device(server, t(12), batch = 500)
        assertEquals(30_000, assertIs<SyncOutcome.Done>(fresh.engine.sync()).pulled)
        assertEquals(30_000, fresh.journal.all().size)
    }
}
