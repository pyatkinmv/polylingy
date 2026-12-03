package com.polylingy.core.sync

import com.polylingy.core.FixedClock
import com.polylingy.core.InMemoryCourseRepository
import com.polylingy.core.InMemoryCourseSettings
import com.polylingy.core.answer
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.Course
import com.polylingy.core.content.CourseJson
import com.polylingy.core.content.PickerSpec
import com.polylingy.core.content.Topic
import com.polylingy.core.journal.EventEnvelope
import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.learning.AllCorrect
import com.polylingy.core.learning.Consecutive
import com.polylingy.core.learning.CourseRules
import com.polylingy.core.learning.Ladder
import com.polylingy.core.learning.replay
import com.polylingy.core.learning.toPicker
import kotlin.random.Random
import kotlin.time.Instant
import kotlin.uuid.Uuid

class InMemorySyncJournal : SyncJournal {
    private val events = LinkedHashMap<Uuid, EventEnvelope>()
    private val sent = mutableSetOf<Uuid>()
    private val heldRaw = LinkedHashMap<Uuid, RawEvent>()

    override fun append(event: EventEnvelope) { events.putIfAbsent(event.eventId, event) }
    override fun all() = events.values.toList()
    override fun unsent(limit: Int) = events.values.filter { it.eventId !in sent }.take(limit)
    override fun markSent(ids: Collection<Uuid>) { sent += ids }
    override fun receive(events: List<EventEnvelope>): Int {
        var added = 0
        for (e in events) if (this.events.putIfAbsent(e.eventId, e) == null) added++
        sent += events.map { it.eventId }
        return added
    }
    override fun held() = heldRaw.values.toList()
    override fun hold(events: List<RawEvent>) { for (e in events) heldRaw.putIfAbsent(e.eventId, e) }
    override fun release(ids: Collection<Uuid>) { ids.forEach(heldRaw::remove) }
}

class InMemorySyncState : SyncState {
    private var seq = 0L
    override fun cursor() = seq
    override fun saveCursor(seq: Long) { this.seq = seq }
}

class InMemoryMyCourses : MyCoursesStore {
    private val rows = mutableMapOf<Uuid, MyCourseEntry>()
    override fun all() = rows.values.toList()
    override fun put(entry: MyCourseEntry) { rows[entry.courseId] = entry }
}

/** Installs a published course by reading its JSON into the device's repository, as the app's library will. */
class TestInstaller(private val courses: InMemoryCourseRepository) : CourseInstaller {
    override fun install(course: PublishedCourse, files: Map<String, ByteArray>) {
        courses.save(CourseJson.readStored(course.json, course.minAppVersion))
    }
    override fun remove(courseId: Uuid) { courses.delete(courseId) }
}

val appVersion = AppVersion(0, 8, 11)

fun published(course: Course, minApp: AppVersion = appVersion, version: Int = course.version) =
    PublishedCourse(course.id, version, "hash-${course.id}-$version", minApp, CourseJson.write(course.copy(version = version, minAppVersion = minApp)))

/** One device of the learner, with its own clock, storage and engine; [server] is the learner's server. */
class Device(val server: SyncServer, now: ZonedInstant, version: AppVersion = appVersion, batch: Int = 500) {
    val clock = FixedClock(now)
    val deviceId = Uuid.random()
    val journal = InMemorySyncJournal()
    val state = InMemorySyncState()
    val myCourses = InMemoryMyCourses()
    val courses = InMemoryCourseRepository()
    val settings = InMemoryCourseSettings()
    val engine = SyncEngine(server, journal, state, myCourses, courses, settings, TestInstaller(courses), clock, version, batch)

    fun respond(course: Course, topic: Topic, correct: Boolean, at: ZonedInstant): EventEnvelope =
        answer(course, topic, correct, at).copy(deviceId = deviceId).also(journal::append)

    fun add(course: Course, at: Instant) {
        courses.save(course)
        myCourses.put(MyCourseEntry(course.id, true, at))
    }

    /** What `replay` says of [topic] with fixed rules: the same journal must give the same state on every device. */
    fun state(course: Course, topic: Topic) = replay(course, journal.all(), rules).getValue(topic.id)

    private val rules = CourseRules(AllCorrect(), Consecutive(2, 1), Ladder(), PickerSpec.Conveyor().toPicker(Random(0)))
}

/** A connection that can be cut: after [failAfter] more requests every request throws [ConnectionLost], as a lost network would. */
class FlakyServer(private val inner: SyncServer) : SyncServer {
    class ConnectionLost : RuntimeException("The connection was lost")

    var failAfter: Int? = null

    private fun request() {
        val left = failAfter ?: return
        if (left <= 0) throw ConnectionLost()
        failAfter = left - 1
    }

    override fun open(protocol: Int, clientNow: kotlin.time.Instant): SyncSession {
        val session = inner.open(protocol, clientNow)
        return object : SyncSession {
            override fun push(events: List<RawEvent>) = run { request(); session.push(events) }
            override fun pull(after: Long, limit: Int) = run { request(); session.pull(after, limit) }
            override fun settings() = run { request(); session.settings() }
            override fun putSettings(entry: SettingsEntry) = run { request(); session.putSettings(entry) }
            override fun myCourses() = run { request(); session.myCourses() }
            override fun putMyCourse(entry: MyCourseEntry) = run { request(); session.putMyCourse(entry) }
            override fun course(id: Uuid) = run { request(); session.course(id) }
        }
    }
}
