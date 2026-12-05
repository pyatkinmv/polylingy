package com.polylingy.app.account

import com.polylingy.client.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class SyncNoticeTest {
    private val at = Instant.parse("2026-12-05T10:00:00Z")

    @Test fun everyKindOfChangeHasItsLine() {
        val sync = SyncResult.Synced(at, installed = 3, needUpdate = 2, addedNames = listOf("Spanish"), removedNames = listOf("German"), pulled = 1)
        assertEquals(
            listOf(
                "“Spanish” was added from your library.",
                "2 courses were added from your library.",
                "“German” was removed here: you took it off on another device.",
                "2 courses need a newer version of the app.",
                "1 answer came from your other devices.",
            ),
            syncNoticeLines(sync),
        )
    }

    @Test fun aSyncThatChangedNothingSaysNothing() {
        val quiet = SyncResult.Synced(at, 0, 0)
        assertEquals(false, quiet.changedSomething)
        assertEquals(emptyList(), syncNoticeLines(quiet))
        assertEquals(true, SyncResult.Synced(at, 0, 0, pulled = 5).changedSomething)
    }
}
