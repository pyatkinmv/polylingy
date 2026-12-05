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

/**
 * Shared by the contract tests: the scenarios "several clients" of docs/server-and-sync.md (D33): two or three devices of one learner and a server. The tests do not
 * know which server: [InMemorySyncContractTest] runs them against the server in memory, and the server's tests (`:server`, which take the
 * compiled tests of `core` on their classpath) against the real one over HTTP. A new learner's server is made by [newServer].
 */
abstract class SyncContractSupport {
    /** The server of a new learner with nothing yet; every call is another learner. */
    protected abstract fun newServer(): SyncServer

    /** What the server's clock shows now. */
    protected abstract fun serverNow(): Instant

    protected val base by lazy { ZonedInstant(Instant.fromEpochSeconds(serverNow().epochSeconds), Moscow) }
    protected val raw by lazy { newServer() }
    protected val server by lazy { FlakyServer(raw) }

    /** The moment [hour] o'clock of the day the tests happen, counted from the server's now (which is 12). */
    protected fun t(hour: Int) = ZonedInstant(base.instant + (hour - 12).hours, Moscow)

    protected fun stored(of: SyncServer = raw): List<ServerEvent> {
        val session = of.open(SYNC_PROTOCOL_VERSION, serverNow())
        val all = mutableListOf<ServerEvent>()
        var after = 0L
        while (true) {
            val page = session.pull(after, 1000)
            all += page.events
            after = page.lastSeq
            if (!page.more) return all
        }
    }
    protected val topic = topic("burn")
    protected val course = course(topic)

    protected fun device(hour: Int = 12, version: AppVersion = appVersion, batch: Int = 500) = Device(server, t(hour), version, batch).also { it.add(course, t(9).instant) }
    protected fun Device.ok() = assertIs<SyncOutcome.Done>(engine.sync())
}
