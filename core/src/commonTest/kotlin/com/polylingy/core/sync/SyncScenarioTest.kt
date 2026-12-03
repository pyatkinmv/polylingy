package com.polylingy.core.sync

import com.polylingy.core.FixedClock
import com.polylingy.core.Moscow
import com.polylingy.core.at
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.PickerSpec
import com.polylingy.core.content.Preset
import com.polylingy.core.content.RulesSpec
import com.polylingy.core.course
import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.topic
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The scenarios "several clients" of docs/server-and-sync.md (D33) that need no network: two or three devices and a server in memory. */
class SyncScenarioTest {
    private val day = LocalDate(2026, 12, 3)
    private val serverClock = FixedClock(at(day, 12))
    private val server = InMemorySyncServer(serverClock)
    private val topic = topic("burn")
    private val course = course(topic)

    private fun device(hour: Int = 12, version: AppVersion = appVersion, batch: Int = 500) = Device(server, at(day, hour), version, batch).also { it.add(course, at(day, 9).instant) }
    private fun Device.ok() = assertIs<SyncOutcome.Done>(engine.sync())

    @Test fun s01TwoDevicesAnswerOfflineAndEndWithTheSameJournalAndProgress() {
        val laptop = device()
        val phone = device()
        laptop.respond(course, topic, false, at(day, 10))
        phone.respond(course, topic, true, ZonedInstant(at(day, 10).instant + 2.minutes, Moscow))
        laptop.respond(course, topic, true, ZonedInstant(at(day, 10).instant + 5.minutes, Moscow))

        laptop.ok(); phone.ok(); laptop.ok()

        val laptopIds = laptop.journal.all().map { it.eventId }.toSet()
        assertEquals(3, laptopIds.size)
        assertEquals(laptopIds, phone.journal.all().map { it.eventId }.toSet())
        assertEquals(laptop.state(course, topic), phone.state(course, topic), "the same events, the same progress")
    }

    @Test fun s02SendingTheSameEventsAgainAddsNothing() {
        val laptop = device()
        val event = laptop.respond(course, topic, true, at(day, 10))
        val session = server.open(SYNC_PROTOCOL_VERSION, serverClock.now.instant)
        session.push(listOf(RawEvent.of(event)))   // the connection broke after the server took it: the laptop doesn't know

        val outcome = laptop.ok()
        assertEquals(0, outcome.pushed, "the server had it already")
        assertEquals(1, server.stored.size)
        assertEquals(PushResult(0, 1), session.push(listOf(RawEvent.of(event))))
        assertEquals(emptyList(), laptop.journal.unsent(10), "marked as sent")
        laptop.ok()
        assertEquals(1, server.stored.size)
        assertEquals(1, laptop.journal.all().size, "its own event coming back is not a second one")
    }

    @Test fun s03AClockOffByMoreThanFiveMinutesStopsTheSync() {
        val phone = device(hour = 13)            // an hour ahead of the server
        phone.respond(course, topic, true, at(day, 13))
        val outcome = phone.engine.sync()
        val off = assertIs<SyncOutcome.ClockOff>(outcome)
        assertEquals(serverClock.now.instant, off.serverNow)
        assertEquals(0, server.stored.size, "nothing was sent")
        assertEquals(1, phone.journal.unsent(10).size)

        phone.clock.now = at(day, 12)             // the user set the time right
        assertEquals(1, phone.ok().pushed)

        val near = Device(server, ZonedInstant(serverClock.now.instant + 4.minutes, TimeZone.UTC))
        assertIs<SyncOutcome.Done>(near.engine.sync(), "four minutes is within the limit")
    }

    @Test fun s04SettingsTheLastChangeWinsWhicheverDeviceSyncsFirst() {
        for (laptopSyncsFirst in listOf(true, false)) {
            val srv = InMemorySyncServer(serverClock)
            val laptop = Device(srv, at(day, 12)).also { it.add(course, at(day, 9).instant) }
            val phone = Device(srv, at(day, 12)).also { it.add(course, at(day, 9).instant) }
            laptop.settings.save(course.id, RulesSpec(Preset.QUICK).resolved(), at(day, 10).instant)
            phone.settings.save(course.id, RulesSpec(Preset.SM2).resolved(), at(day, 11).instant)   // changed later, though the phone's clock is the one that is behind in sync order
            val (first, second) = if (laptopSyncsFirst) laptop to phone else phone to laptop
            first.engine.sync(); second.engine.sync(); first.engine.sync()
            assertEquals(RulesSpec(Preset.SM2).resolved(), laptop.settings.get(course.id), "laptop first: $laptopSyncsFirst")
            assertEquals(RulesSpec(Preset.SM2).resolved(), phone.settings.get(course.id))
            assertEquals(at(day, 11).instant, laptop.settings.updatedAt(course.id))
        }
    }

    @Test fun s10ACourseTakenOutOnOneDeviceIsGoneEverywhereButTheJournalStays() {
        server.publish(published(course))
        val laptop = device(); val phone = device()
        laptop.ok(); phone.ok()
        phone.respond(course, topic, true, at(day, 10))      // offline answers on the phone...
        laptop.myCourses.put(MyCourseEntry(course.id, false, at(day, 11).instant))   // ...while the laptop takes the course out
        laptop.ok()
        assertNull(laptop.courses.get(course.id), "the local copy is removed")

        phone.ok()
        assertNull(phone.courses.get(course.id))
        assertEquals(1, server.stored.size, "the answer is on the server")
        assertEquals(1, phone.journal.all().size, "the journal is untouched")

        laptop.myCourses.put(MyCourseEntry(course.id, true, at(day, 12).instant))    // the course is added again
        laptop.ok()
        assertNotNull(laptop.courses.get(course.id))
        assertEquals(1, laptop.journal.all().size, "the answer given elsewhere in the meantime has come")
        assertEquals(1, laptop.state(course, topic).round.size, "the progress comes back with the course")
    }

    @Test fun s11SigningInWithDataIntoAnAccountThatAlreadyHasSome() {
        server.publish(published(course))
        val old = device()
        old.respond(course, topic, true, at(day, 9))
        old.engine.signIn(); old.settings.save(course.id, RulesSpec(Preset.QUICK).resolved(), at(day, 9).instant); old.engine.sync()

        val guest = Device(server, at(day, 12))           // used as a guest: a local copy of the course, its own answers
        guest.courses.save(course)
        guest.respond(course, topic, false, at(day, 10))
        guest.respond(course, topic, true, at(day, 11))
        val outcome = assertIs<SyncOutcome.Done>(guest.engine.signIn())
        assertEquals(2, outcome.pushed)
        assertEquals(1, outcome.pulled)
        assertEquals(3, guest.journal.all().size)
        assertEquals(3, server.stored.size, "no duplicates")
        assertTrue(guest.myCourses.all().single().present, "the local course is in the list now")
        assertEquals(RulesSpec(Preset.QUICK).resolved(), guest.settings.get(course.id), "the account's settings, the guest had none")

        old.ok()
        assertEquals(old.state(course, topic), guest.state(course, topic))
        assertEquals(3, old.journal.all().size)
    }

    @Test fun signingInTakesTheServersNewerVersionOfACourseInBoth() {
        val guest = Device(server, at(day, 12))
        guest.courses.save(course)
        server.publish(published(course, version = 5))
        server.open(SYNC_PROTOCOL_VERSION, serverClock.now.instant).putMyCourse(MyCourseEntry(course.id, true, at(day, 8).instant))
        val outcome = assertIs<SyncOutcome.Done>(guest.engine.signIn())
        assertEquals(listOf(course.id), outcome.installed)
        assertEquals(5, guest.courses.get(course.id)!!.version)
        assertEquals(topic.id, guest.courses.get(course.id)!!.topics.single().id, "the same ids: the progress stays")
    }

    @Test fun aRegularSyncDoesNotReplaceACourseTheLearnerHas() {
        val laptop = device()
        server.publish(published(course, version = 5))
        laptop.myCourses.put(MyCourseEntry(course.id, true, at(day, 9).instant))
        val outcome = laptop.ok()
        assertEquals(emptyList(), outcome.installed, "updating is the learner's choice")
        assertEquals(1, laptop.courses.get(course.id)!!.version)
    }

    @Test fun aNewDeviceGetsTheCoursesOfTheListAndTheirSettings() {
        server.publish(published(course))
        val laptop = device()
        laptop.settings.save(course.id, RulesSpec(Preset.QUICK).resolved(), at(day, 10).instant)
        laptop.respond(course, topic, true, at(day, 10))
        laptop.ok()

        val fresh = Device(server, at(day, 12))
        val outcome = assertIs<SyncOutcome.Done>(fresh.engine.sync())
        assertEquals(listOf(course.id), outcome.installed)
        assertEquals(RulesSpec(Preset.QUICK).resolved(), fresh.settings.get(course.id))
        assertEquals(1, fresh.journal.all().size)
    }

    @Test fun aCourseThatNeedsANewerAppIsNotInstalled() {
        val newCourse = course(topic("new"))
        server.publish(published(newCourse, minApp = AppVersion(0, 9, 0)))
        server.open(SYNC_PROTOCOL_VERSION, serverClock.now.instant).putMyCourse(MyCourseEntry(newCourse.id, true, at(day, 8).instant))
        val old = Device(server, at(day, 12))
        val outcome = assertIs<SyncOutcome.Done>(old.engine.sync())
        assertEquals(listOf(newCourse.id), outcome.needUpdate)
        assertNull(old.courses.get(newCourse.id))
        val updated = Device(server, at(day, 12), AppVersion(0, 9, 0))
        assertEquals(listOf(newCourse.id), assertIs<SyncOutcome.Done>(updated.engine.sync()).installed)
    }

    @Test fun s14AnInterruptedFirstSyncGoesOnFromWhereItStopped() {
        val big = Device(server, at(day, 12), batch = 100).also { it.add(course, at(day, 9).instant) }
        repeat(450) { big.respond(course, topic, it % 2 == 0, ZonedInstant(at(day, 10).instant + it.minutes, Moscow)) }

        server.failAfterRequests = 2                       // two pushes, then the connection is lost
        assertFailsWith<InMemorySyncServer.ConnectionLost> { big.engine.sync() }
        assertEquals(200, server.stored.size)
        assertEquals(250, big.journal.unsent(1000).size, "what the server took is marked, the rest waits")

        server.failAfterRequests = null
        assertEquals(250, big.ok().pushed)
        assertEquals(450, server.stored.size, "no duplicates")

        val fresh = Device(server, at(day, 12), batch = 100)
        server.failAfterRequests = 3                       // a new device: pulls a few pages, then the connection is lost
        assertFailsWith<InMemorySyncServer.ConnectionLost> { fresh.engine.sync() }
        val partway = fresh.journal.all().size
        assertTrue(partway in 1..449, "$partway")
        server.failAfterRequests = null
        fresh.ok()
        assertEquals(450, fresh.journal.all().size)
        assertEquals(450, fresh.journal.all().map { it.eventId }.toSet().size)
    }

    @Test fun s15AnEventThisAppDoesNotKnowPassesThroughUnchanged() {
        val newer = """{"eventId":"${Uuid.random()}","deviceId":"${Uuid.random()}","occurredAt":"2026-12-03T10:00:00+03:00[Europe/Moscow]","schemaVersion":9,"event":{"type":"WordStarred","courseId":"${course.id}","word":"burn"}}"""
        val raw = RawEvent.parse(newer)
        assertEquals("WordStarred", raw.eventType)
        assertEquals(course.id, raw.courseId)
        server.open(SYNC_PROTOCOL_VERSION, serverClock.now.instant).push(listOf(raw))

        val laptop = device()
        laptop.respond(course, topic, true, at(day, 11))
        val outcome = laptop.ok()
        assertEquals(1, outcome.held)
        assertEquals(1, laptop.journal.all().size, "not replayed")
        assertEquals(listOf(newer), laptop.journal.held().map { it.json }, "kept as it came")
        assertEquals(newer, server.stored.first().raw.json, "the server kept it as it came")
        laptop.ok()
        assertEquals(1, laptop.journal.held().size, "held once")
    }

    @Test fun anEventHeldForBeingUnknownIsTakenInWhenTheAppCanReadIt() {
        val laptop = device()
        val event = laptop.respond(course, topic, true, at(day, 11))
        val raw = RawEvent.of(event)
        val other = Device(server, at(day, 12))
        other.journal.hold(listOf(raw))                     // held earlier, now this app can read it
        other.add(course, at(day, 9).instant)
        other.ok()
        assertEquals(listOf(event.eventId), other.journal.all().map { it.eventId })
        assertEquals(emptyList(), other.journal.held())
    }

    @Test fun anUnsupportedProtocolIsReported() {
        val outcome = assertIs<SyncOutcome.Unsupported>(
            runCatching { server.open(2, serverClock.now.instant) }.exceptionOrNull()?.let { SyncOutcome.Unsupported((it as UnsupportedProtocolException).supported) },
        )
        assertEquals(listOf(1), outcome.serverSpeaks)
    }

    @Test fun t7ALongJournalSyncsInPages() {
        val big = Device(server, at(day, 12), batch = 500).also { it.add(course, at(day, 9).instant) }
        repeat(30_000) { big.respond(course, topic, true, ZonedInstant(Instant.fromEpochSeconds(1_700_000_000L + it), TimeZone.UTC)) }
        assertEquals(30_000, big.ok().pushed)
        val fresh = Device(server, at(day, 12), batch = 500)
        assertEquals(30_000, assertIs<SyncOutcome.Done>(fresh.engine.sync()).pulled)
        assertEquals(30_000, fresh.journal.all().size)
    }
}
