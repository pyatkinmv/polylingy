package com.polylingy.client

import app.cash.sqldelight.db.SqlDriver
import com.polylingy.client.db.PolylingyDb
import com.polylingy.content.ContentFormatException
import com.polylingy.content.ContentJson
import com.polylingy.content.Problem
import com.polylingy.core.PolylingyJson
import com.polylingy.core.content.Course
import com.polylingy.core.content.CourseFormatException
import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.CourseJson
import com.polylingy.core.content.RulesSpec
import com.polylingy.core.journal.EventEnvelope
import com.polylingy.core.ports.CourseRepository
import com.polylingy.core.ports.CourseSettingsRepository
import com.polylingy.core.sync.MyCourseEntry
import com.polylingy.core.sync.MyCoursesStore
import com.polylingy.core.sync.RawEvent
import com.polylingy.core.sync.SyncJournal
import com.polylingy.core.sync.SyncState
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger {}

/** Everything a client keeps on disk: course documents, their settings, the journal and installation settings. */
class LocalStorage(private val driver: SqlDriver) : AutoCloseable {
    private val db = PolylingyDb(driver)

    private val courseRepository = SqlCourseRepository(db)
    val courses: CourseRepository = courseRepository
    val courseSettings: CourseSettingsRepository = SqlCourseSettings(db)
    private val eventLog = SqlEventLog(db)
    val journal: SyncJournal = eventLog

    /** Where this device got to in the server's journal, and the learner's list of courses (sync, docs/server-and-sync.md). */
    val syncState: SyncState = SqlSyncState(db)
    val myCourses: MyCoursesStore = SqlMyCourses(db)

    /** How many answers were written here and are not yet known to the server. */
    fun unsentCount(): Int = db.journalEventQueries.countUnsent().executeAsOne().toInt()

    /**
     * Clears the installation of everything the learner owns: courses, settings, the journal, held events, the list of courses and every
     * setting but the device id and the window's place (so the session, the cursor and the account go). Signing out does it, once the
     * server has everything. The files of the courses' pictures are the caller's.
     */
    fun wipe() {
        db.transaction {
            db.journalEventQueries.deleteAll()
            db.heldEventQueries.deleteAll()
            db.myCourseQueries.deleteAll()
            db.courseDocumentQueries.deleteAll()
            db.courseSettingsQueries.deleteAll()
            db.settingQueries.deleteAllBut(KEPT_SETTINGS)
        }
        eventLog.forgetCache()
        courseRepository.forgetCache()
    }

    /** Stored courses this version can't read; [courses] leaves them out. Removing one goes through [courses] as usual. */
    fun brokenCourses(): List<BrokenCourse> = courseRepository.broken()

    /** Random id generated on first use and kept for this installation. */
    val deviceId: Uuid by lazy {
        db.settingQueries.selectValue(DEVICE_ID).executeAsOneOrNull()?.let(Uuid::parse)
            ?: Uuid.random().also { db.settingQueries.upsert(DEVICE_ID, it.toString()) }
    }

    /** An installation setting (e.g. where the window was), or null when it was never saved. */
    fun setting(key: String): String? = db.settingQueries.selectValue(key).executeAsOneOrNull()

    fun saveSetting(key: String, value: String) = db.settingQueries.upsert(key, value)

    fun clearSetting(key: String) { db.settingQueries.deleteByKey(key) }

    override fun close() = driver.close()

    private companion object {
        const val DEVICE_ID = "device_id"

        /** What outlives a wipe: this installation's id and the window's place (see `Main.kt`). */
        val KEPT_SETTINGS = listOf(DEVICE_ID, "window")
    }
}

/**
 * A stored course that no longer reads, e.g. after its format changed during development. [name] is taken from the
 * document if it has one; [problems] say what is wrong, with paths.
 */
data class BrokenCourse(val id: Uuid, val name: String?, val problems: List<Problem>)

internal class SqlCourseRepository(private val db: PolylingyDb) : CourseRepository {
    /**
     * Decoded courses: a big course (4 MB of JSON) takes a tenth of a second to read, and every screen and every answer asks for
     * it. This repository is the only writer of the table in this process, so what it saved or read last is what is stored.
     */
    private val decoded = HashMap<String, Course>()

    /** Every course that reads; the others are logged and left out, see [broken]. */
    @Synchronized override fun all(): List<Course> = db.courseDocumentQueries.selectAll().executeAsList().mapNotNull { row ->
        try {
            decoded[row.id] ?: decode(row.body, row.min_app_version).also { decoded[row.id] = it }
        } catch (e: CourseFormatException) {
            log.error { "Stored course ${row.id} can't be read: ${e.problems.joinToString("; ")}" }
            null
        }
    }

    fun broken(): List<BrokenCourse> = db.courseDocumentQueries.selectAll().executeAsList().mapNotNull { row ->
        try {
            decode(row.body, row.min_app_version)
            null
        } catch (e: CourseFormatException) {
            val name = runCatching { Json.parseToJsonElement(row.body).jsonObject["name"]?.jsonPrimitive?.content }.getOrNull()
            BrokenCourse(Uuid.parse(row.id), name, e.problems)
        }
    }

    @Synchronized override fun get(id: Uuid): Course? = decoded[id.toString()]
        ?: db.courseDocumentQueries.selectById(id.toString()).executeAsOneOrNull()?.let { decode(it.body, it.min_app_version) }?.also { decoded[id.toString()] = it }

    @Synchronized override fun save(course: Course) {
        val body = CourseJson.write(course)
        db.courseDocumentQueries.upsert(course.id.toString(), course.version.toLong(), course.updatedAt.toString(), body, (course.minAppVersion ?: AppVersion.ZERO).toString())
        decoded.remove(course.id.toString())
    }

    @Synchronized fun forgetCache() = decoded.clear()

    @Synchronized override fun delete(id: Uuid) {
        db.courseDocumentQueries.deleteById(id.toString())
        decoded.remove(id.toString())
    }

    /** A stamp this version can't read counts as the oldest: every migration then applies, which is what a document of no known age needs. */
    private fun decode(body: String, minAppVersion: String) = CourseJson.readStored(body, AppVersion.parseOrNull(minAppVersion) ?: AppVersion.ZERO)
}

internal class SqlCourseSettings(private val db: PolylingyDb) : CourseSettingsRepository {
    /** The stored settings; ones this version can't read are logged and treated as none, so the course's rules apply. */
    override fun get(courseId: Uuid): RulesSpec? {
        val body = db.courseSettingsQueries.selectBody(courseId.toString()).executeAsOneOrNull() ?: return null
        return try {
            ContentJson.decode(RulesSpec.serializer(), body)
        } catch (e: ContentFormatException) {
            log.error { "Settings of course $courseId can't be read (${e.problem}); using the course's own rules" }
            null
        }
    }

    override fun updatedAt(courseId: Uuid): Instant? =
        db.courseSettingsQueries.selectUpdatedAt(courseId.toString()).executeAsOneOrNull()?.let { Instant.parse(it) }

    override fun save(courseId: Uuid, rules: RulesSpec, updatedAt: Instant) {
        db.courseSettingsQueries.upsert(courseId.toString(), updatedAt.toString(), ContentJson.strict.encodeToString(RulesSpec.serializer(), rules))
    }

    override fun delete(courseId: Uuid) {
        db.courseSettingsQueries.deleteById(courseId.toString())
    }
}

/**
 * The journal on disk. Every screen replays all of it, and decoding tens of thousands of events costs a third of a second, so
 * the decoded events are kept in memory after the first read and each append is added to them; this process is the only one that
 * writes the file, and an event whose id is already in the journal is skipped here as it is in the table.
 */
internal class SqlEventLog(private val db: PolylingyDb) : SyncJournal {
    private var cache: LinkedHashMap<Uuid, EventEnvelope>? = null

    @Synchronized override fun append(event: EventEnvelope) {
        val json = PolylingyJson.encodeToJsonElement(EventEnvelope.serializer(), event).jsonObject
        db.journalEventQueries.insert(
            event_id = event.eventId.toString(),
            occurred_at = event.occurredAt.toString(),
            schema_version = event.schemaVersion.toLong(),
            type = json.getValue("event").jsonObject.getValue("type").jsonPrimitive.content,
            body = json.toString(),
        )
        cache?.putIfAbsent(event.eventId, event)
    }

    @Synchronized fun forgetCache() { cache = null }

    override fun unsent(limit: Int): List<EventEnvelope> =
        db.journalEventQueries.selectUnsent(limit.toLong()).executeAsList().map { PolylingyJson.decodeFromString(EventEnvelope.serializer(), it) }

    override fun markSent(ids: Collection<Uuid>) {
        db.transaction { ids.forEach { db.journalEventQueries.markSent(it.toString()) } }
    }

    @Synchronized override fun receive(events: List<EventEnvelope>): Int {
        var added = 0
        db.transaction {
            for (event in events) {
                if (cache?.containsKey(event.eventId) ?: (db.journalEventQueries.countById(event.eventId.toString()).executeAsOne() > 0)) continue
                val json = PolylingyJson.encodeToJsonElement(EventEnvelope.serializer(), event).jsonObject
                db.journalEventQueries.insertReceived(
                    event_id = event.eventId.toString(),
                    occurred_at = event.occurredAt.toString(),
                    schema_version = event.schemaVersion.toLong(),
                    type = json.getValue("event").jsonObject.getValue("type").jsonPrimitive.content,
                    body = json.toString(),
                )
                cache?.putIfAbsent(event.eventId, event)
                added++
            }
        }
        return added
    }

    override fun held(): List<RawEvent> = db.heldEventQueries.selectAll().executeAsList().map(RawEvent::parse)

    override fun hold(events: List<RawEvent>) {
        db.transaction { events.forEach { db.heldEventQueries.insert(it.eventId.toString(), it.json) } }
    }

    override fun release(ids: Collection<Uuid>) {
        db.transaction { ids.forEach { db.heldEventQueries.deleteById(it.toString()) } }
    }

    @Synchronized override fun all(): List<EventEnvelope> =
        (cache ?: load().also { cache = it }).values.toList()

    private fun load(): LinkedHashMap<Uuid, EventEnvelope> {
        val events = LinkedHashMap<Uuid, EventEnvelope>()
        for (body in db.journalEventQueries.selectAll().executeAsList()) {
            val event = PolylingyJson.decodeFromString(EventEnvelope.serializer(), body)
            events.putIfAbsent(event.eventId, event)
        }
        return events
    }
}

/** The cursor in the server's journal, kept among the installation's settings. */
internal class SqlSyncState(private val db: PolylingyDb) : SyncState {
    override fun cursor(): Long = db.settingQueries.selectValue(CURSOR).executeAsOneOrNull()?.toLongOrNull() ?: 0L
    override fun saveCursor(seq: Long) { db.settingQueries.upsert(CURSOR, seq.toString()) }

    companion object {
        const val CURSOR = "sync_cursor"
    }
}

internal class SqlMyCourses(private val db: PolylingyDb) : MyCoursesStore {
    override fun all(): List<MyCourseEntry> = db.myCourseQueries.selectAll().executeAsList().map {
        MyCourseEntry(Uuid.parse(it.course_id), it.present != 0L, Instant.parse(it.changed_at))
    }

    override fun put(entry: MyCourseEntry) { db.myCourseQueries.upsert(entry.courseId.toString(), if (entry.present) 1L else 0L, entry.changedAt.toString()) }
}
