package com.polylingy.core.sync

import com.polylingy.core.ports.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The server of one learner, in memory: it behaves as the real one must (docs/server-and-sync.md): the events deduplicated by
 * `eventId` and numbered in order of arrival, the clock check, settings and "my courses" where the later change wins. The same
 * contract tests are meant to run against the real server. Catalog courses are put in with [publish].
 */
class InMemorySyncServer(private val clock: Clock, private val maxSkew: kotlin.time.Duration = MAX_CLOCK_SKEW) : SyncServer {
    private val events = mutableListOf<ServerEvent>()
    private val ids = mutableSetOf<Uuid>()
    private val settings = mutableMapOf<Uuid, SettingsEntry>()
    private val myCourses = mutableMapOf<Uuid, MyCourseEntry>()
    private val catalog = mutableMapOf<Uuid, PublishedCourse>()

    /** Events stored so far, in order: for tests to look at. */
    val stored: List<ServerEvent> get() = events.toList()

    /** Makes the next requests fail as a lost connection would, after [count] more successful ones (for tests of an interrupted sync). */
    var failAfterRequests: Int? = null

    fun publish(course: PublishedCourse) { catalog[course.id] = course }
    fun unpublish(id: Uuid) { catalog.remove(id) }

    private fun request() {
        val left = failAfterRequests ?: return
        if (left <= 0) throw ConnectionLost()
        failAfterRequests = left - 1
    }

    override fun open(protocol: Int, clientNow: Instant): SyncSession {
        if (protocol != SYNC_PROTOCOL_VERSION) throw UnsupportedProtocolException(listOf(SYNC_PROTOCOL_VERSION))
        val now = clock.now().instant
        val skew = if (clientNow > now) clientNow - now else now - clientNow
        if (skew > maxSkew) throw ClockSkewException(now, skew)
        return Session()
    }

    class ConnectionLost : RuntimeException("The connection was lost")

    private inner class Session : SyncSession {
        override fun push(events: List<RawEvent>): PushResult {
            request()
            var accepted = 0
            for (raw in events) {
                if (!ids.add(raw.eventId)) continue
                this@InMemorySyncServer.events += ServerEvent(this@InMemorySyncServer.events.size + 1L, clock.now().instant, raw)
                accepted++
            }
            return PushResult(accepted, events.size - accepted)
        }

        override fun pull(after: Long, limit: Int): EventPage {
            request()
            require(limit > 0) { "A page needs a positive limit" }
            val page = events.filter { it.seq > after }.take(limit)
            val last = page.lastOrNull()?.seq ?: after
            return EventPage(page, last, more = events.any { it.seq > last })
        }

        override fun settings(): List<SettingsEntry> { request(); return settings.values.toList() }

        override fun putSettings(entry: SettingsEntry): SettingsEntry {
            request()
            val held = settings[entry.courseId]
            if (held == null || entry.updatedAt >= held.updatedAt) settings[entry.courseId] = entry
            return settings.getValue(entry.courseId)
        }

        override fun myCourses(): List<MyCourseEntry> { request(); return myCourses.values.toList() }

        override fun putMyCourse(entry: MyCourseEntry): MyCourseEntry {
            request()
            val held = myCourses[entry.courseId]
            if (held == null || entry.changedAt >= held.changedAt) myCourses[entry.courseId] = entry
            return myCourses.getValue(entry.courseId)
        }

        override fun course(id: Uuid): PublishedCourse? { request(); return catalog[id] }
    }
}
