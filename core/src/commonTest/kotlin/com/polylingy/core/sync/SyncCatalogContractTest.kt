package com.polylingy.core.sync

import com.polylingy.core.Moscow
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.PickerSpec
import com.polylingy.core.content.Preset
import com.polylingy.core.content.RulesSpec
import com.polylingy.core.course
import com.polylingy.core.journal.ZonedInstant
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


/** The same, for what needs courses in the catalog: [publish] puts one there by whatever means the server has. */
abstract class SyncCatalogContractTest : SyncContractSupport() {
    /** Makes [course] part of the server's catalog. */
    protected abstract fun publish(course: PublishedCourse)

    @Test fun s10ACourseTakenOutOnOneDeviceIsGoneEverywhereButTheJournalStays() {
        publish(published(course))
        val laptop = device(); val phone = device()
        laptop.ok(); phone.ok()
        phone.respond(course, topic, true, t(10))      // offline answers on the phone...
        laptop.myCourses.put(MyCourseEntry(course.id, false, t(11).instant))   // ...while the laptop takes the course out
        laptop.ok()
        assertNull(laptop.courses.get(course.id), "the local copy is removed")

        phone.ok()
        assertNull(phone.courses.get(course.id))
        assertEquals(1, stored().size, "the answer is on the server")
        assertEquals(1, phone.journal.all().size, "the journal is untouched")

        laptop.myCourses.put(MyCourseEntry(course.id, true, t(12).instant))    // the course is added again
        laptop.ok()
        assertNotNull(laptop.courses.get(course.id))
        assertEquals(1, laptop.journal.all().size, "the answer given elsewhere in the meantime has come")
        assertEquals(1, laptop.state(course, topic).round.size, "the progress comes back with the course")
    }

    @Test fun s11SigningInWithDataIntoAnAccountThatAlreadyHasSome() {
        publish(published(course))
        val old = device()
        old.respond(course, topic, true, t(9))
        old.engine.signIn(); old.settings.save(course.id, RulesSpec(Preset.QUICK).resolved(), t(9).instant); old.engine.sync()

        val guest = Device(server, t(12))           // used as a guest: a local copy of the course, its own answers
        guest.courses.save(course)
        guest.respond(course, topic, false, t(10))
        guest.respond(course, topic, true, t(11))
        val outcome = assertIs<SyncOutcome.Done>(guest.engine.signIn())
        assertEquals(2, outcome.pushed)
        assertEquals(1, outcome.pulled)
        assertEquals(3, guest.journal.all().size)
        assertEquals(3, stored().size, "no duplicates")
        assertTrue(guest.myCourses.all().single().present, "the local course is in the list now")
        assertEquals(RulesSpec(Preset.QUICK).resolved(), guest.settings.get(course.id), "the account's settings, the guest had none")

        old.ok()
        assertEquals(old.state(course, topic), guest.state(course, topic))
        assertEquals(3, old.journal.all().size)
    }

    @Test fun signingInTakesTheServersNewerVersionOfACourseInBoth() {
        val guest = Device(server, t(12))
        guest.courses.save(course)
        publish(published(course, version = 5))
        server.open(SYNC_PROTOCOL_VERSION, serverNow()).putMyCourse(MyCourseEntry(course.id, true, t(8).instant))
        val outcome = assertIs<SyncOutcome.Done>(guest.engine.signIn())
        assertEquals(listOf(course.id), outcome.installed)
        assertEquals(5, guest.courses.get(course.id)!!.version)
        assertEquals(topic.id, guest.courses.get(course.id)!!.topics.single().id, "the same ids: the progress stays")
    }

    @Test fun aRegularSyncDoesNotReplaceACourseTheLearnerHas() {
        val laptop = device()
        publish(published(course, version = 5))
        laptop.myCourses.put(MyCourseEntry(course.id, true, t(9).instant))
        val outcome = laptop.ok()
        assertEquals(emptyList(), outcome.installed, "updating is the learner's choice")
        assertEquals(1, laptop.courses.get(course.id)!!.version)
    }

    @Test fun aNewDeviceGetsTheCoursesOfTheListAndTheirSettings() {
        publish(published(course))
        val laptop = device()
        laptop.settings.save(course.id, RulesSpec(Preset.QUICK).resolved(), t(10).instant)
        laptop.respond(course, topic, true, t(10))
        laptop.ok()

        val fresh = Device(server, t(12))
        val outcome = assertIs<SyncOutcome.Done>(fresh.engine.sync())
        assertEquals(listOf(course.id), outcome.installed)
        assertEquals(RulesSpec(Preset.QUICK).resolved(), fresh.settings.get(course.id))
        assertEquals(1, fresh.journal.all().size)
    }

    @Test fun aCourseThatNeedsANewerAppIsNotInstalled() {
        val newCourse = course(topic("new"))
        publish(published(newCourse, minApp = AppVersion(0, 9, 0)))
        server.open(SYNC_PROTOCOL_VERSION, serverNow()).putMyCourse(MyCourseEntry(newCourse.id, true, t(8).instant))
        val old = Device(server, t(12))
        val outcome = assertIs<SyncOutcome.Done>(old.engine.sync())
        assertEquals(listOf(newCourse.id), outcome.needUpdate)
        assertNull(old.courses.get(newCourse.id))
        val updated = Device(server, t(12), AppVersion(0, 9, 0))
        assertEquals(listOf(newCourse.id), assertIs<SyncOutcome.Done>(updated.engine.sync()).installed)
    }
}
