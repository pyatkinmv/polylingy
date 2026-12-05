package com.polylingy.client

import com.polylingy.core.content.AppVersion
import com.polylingy.core.content.CourseService
import com.polylingy.core.journal.ZonedInstant
import com.polylingy.core.ports.Clock
import com.polylingy.core.sync.InMemorySyncServer
import com.polylingy.core.sync.SyncEngine
import com.polylingy.core.sync.SyncServer
import kotlinx.datetime.TimeZone
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The account of a device: signing in and out, the session kept, the results of a sync told in the app's words. */
class AccountTest {
    private val storage = DesktopStorage.inMemory()
    private val dir = Files.createTempDirectory("polylingy-account")
    private val now = Instant.parse("2026-12-05T10:00:00Z")
    private val clock = Clock { ZonedInstant(now, TimeZone.UTC) }
    private val appVersion = AppVersion(0, 9, 0)

    /** Every person has a server of their own, as with the real one. */
    private val servers = mutableMapOf<String, InMemorySyncServer>()
    private val sessions = mutableMapOf<String, String>() // token → user
    private var offline = false

    private val api = object : AccountApi {
        val revoked = mutableListOf<String>()
        override fun signInDev(email: String, deviceId: Uuid, deviceName: String): AccountSession {
            if (offline) throw AccountException(true, "Can't reach the server")
            val user = "user-${email.lowercase()}"
            val token = "token-${sessions.size}"
            sessions[token] = user
            servers.getOrPut(user) { InMemorySyncServer(clock) }
            return AccountSession(user, token, email.lowercase())
        }
        override fun devices(token: String) = listOf(DeviceSession("s1", "This computer", now, true), DeviceSession("s2", "Phone", now, false))
        override fun revoke(token: String, sessionId: String) { revoked += sessionId; sessions.remove(token) }
        override fun signOutEverywhere(token: String) { sessions.keys.removeAll { true } }
    }

    private val library = CourseLibrary(
        storage.courses, CourseService(storage.courses, storage.courseSettings, clock, appVersion), FileImageStore(dir.resolve("images")), { error("no network") }, CourseArchive, clock,
    )

    private fun serverFor(token: String): SyncServer {
        if (offline) error("connection refused")
        val user = sessions[token] ?: throw SyncHttpException(401, "HTTP 401")
        return servers.getValue(user)
    }

    private val account = Account(
        storage, api, ::serverFor,
        { SyncEngine(it, storage.journal, storage.syncState, storage.myCourses, storage.courses, storage.courseSettings, LibraryCourseInstaller(storage.courses, library), clock, appVersion) },
        { now },
    )

    @AfterTest fun cleanUp() { storage.close(); dir.toFile().deleteRecursively() }

    @Test fun signingInKeepsTheSessionAndSyncs() {
        assertNull(account.current())
        val result = account.signInDev("  Ann@Example.com ")
        assertEquals(SyncResult.Synced(now, 0, 0), result)
        assertEquals("ann@example.com", account.current()!!.email)
        assertEquals(now, account.lastSynced())
        assertIs<SyncResult.Synced>(account.sync())
    }

    @Test fun anUnreachableServerIsOfflineAndTheSessionStays() {
        account.signInDev("ann@example.com")
        offline = true
        assertIs<SyncResult.Offline>(account.sync())
        assertNotNull(account.current(), "no connection is not a sign-out")
        assertFailsWith<AccountException> { account.signInDev("bob@example.com") }
    }

    @Test fun aSessionTheServerForgotMeansSignedOutElsewhereAndTheDataStays() {
        account.signInDev("ann@example.com")
        sessions.clear()
        assertEquals(SyncResult.SignedOutElsewhere, account.sync())
        assertNull(account.current())
        assertEquals(SyncResult.Failed("Not signed in"), account.sync())
    }

    @Test fun signingOutRevokesThisSessionAndLeavesTheDevicesData() {
        account.signInDev("ann@example.com")
        val answers = storage.journal.all().size
        account.signOut()
        assertEquals(listOf("s1"), api.revoked)
        assertNull(account.current())
        assertEquals(answers, storage.journal.all().size)
    }

    @Test fun signingOutEverywhereEndsAllSessions() {
        account.signInDev("ann@example.com")
        account.signOutEverywhere()
        assertNull(account.current())
        assertTrue(sessions.isEmpty())
    }

    @Test fun anotherPersonSigningInForgetsTheLinkToThePreviousAccount() {
        account.signInDev("ann@example.com")
        storage.syncState.saveCursor(7)
        account.signOut()
        account.signInDev("ann@example.com")
        assertEquals(7L, storage.syncState.cursor(), "the same person: the place in the journal is kept")
        account.signOut()
        account.signInDev("bob@example.com")
        assertEquals(0L, storage.syncState.cursor(), "the other person starts from the start")
    }

    @Test fun clockAndProtocolProblemsAreToldAsTheyAre() {
        account.signInDev("ann@example.com")
        val skewed = Account(
            storage, api, ::serverFor,
            { SyncEngine(it, storage.journal, storage.syncState, storage.myCourses, storage.courses, storage.courseSettings, LibraryCourseInstaller(storage.courses, library), Clock { ZonedInstant(now + kotlin.time.Duration.parse("1h"), TimeZone.UTC) }, appVersion) },
            { now },
        )
        assertIs<SyncResult.ClockOff>(skewed.sync())
    }
}
