package com.polylingy.core.sync

import com.polylingy.core.FixedClock
import com.polylingy.core.at
import kotlinx.datetime.LocalDate

/** The contract against the server in memory. */
class InMemorySyncContractTest : SyncContractTest() {
    private val clock = FixedClock(at(LocalDate(2026, 12, 3), 12))
    override fun newServer(): SyncServer = InMemorySyncServer(clock)
    override fun serverNow() = clock.now.instant
}

class InMemorySyncCatalogContractTest : SyncCatalogContractTest() {
    private val clock = FixedClock(at(LocalDate(2026, 12, 3), 12))
    private val memory = InMemorySyncServer(clock)
    override fun newServer(): SyncServer = memory
    override fun serverNow() = clock.now.instant
    override fun publish(course: PublishedCourse) { memory.publish(course) }
}
