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
        beforeWipe = { wiped += it },
    )
    private val wiped = mutableListOf<Uuid>()

    private fun answer() = storage.journal.append(
        com.polylingy.core.journal.EventEnvelope(
            Uuid.random(), storage.deviceId, ZonedInstant(now, TimeZone.UTC),
            event = com.polylingy.core.journal.AnswerSubmitted(Uuid.random(), Uuid.random(), Uuid.random(), 1, com.polylingy.content.Response.Blanks(listOf("x")), listOf(com.polylingy.content.ItemResult.CORRECT)),
        ),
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

    @Test fun signingOutSavesEverythingThenEndsTheSessionAndClearsTheComputer() {
        account.signInDev("ann@example.com")
        answer(); answer()
        assertEquals(2, account.unsent())
        assertEquals(SignOutResult.Done, account.signOut())
        assertEquals(listOf("s1"), api.revoked)
        assertNull(account.current())
        assertEquals(0, storage.journal.all().size)
        assertNull(account.previousEmail(), "nothing is left to sign in again for")
        assertEquals(2, servers.getValue("user-ann@example.com").open(1, now).pull(0, 10).events.size, "the server has the answers")
    }

    @Test fun signingOutOfflineClearsNothing() {
        account.signInDev("ann@example.com")
        answer()
        offline = true
        val result = assertIs<SignOutResult.Blocked>(account.signOut())
        assertEquals(1, result.unsent)
        assertNotNull(account.current(), "still signed in")
        assertEquals(1, storage.journal.all().size)
        assertTrue(api.revoked.isEmpty())
        offline = false
        assertEquals(SignOutResult.Done, account.signOut())
    }

    @Test fun signingOutAfterTheSessionEndedElsewhereClearsNothingAndAsksToSignInAgain() {
        account.signInDev("ann@example.com")
        answer()
        sessions.clear()
        assertEquals(SignOutResult.SessionEnded, account.signOut())
        assertNull(account.current())
        assertEquals(1, storage.journal.all().size)
        assertEquals("ann@example.com", account.previousEmail())
        assertEquals(1, account.unsent())
    }

    @Test fun signingInAgainAsTheSamePersonAfterTheSessionEndedSendsWhatWaited() {
        account.signInDev("ann@example.com")
        sessions.clear()
        answer(); answer(); answer()
        assertEquals(SyncResult.SignedOutElsewhere, account.sync())
        assertIs<SyncResult.Synced>(account.signInDev("ann@example.com"))
        assertEquals(0, account.unsent())
        assertEquals(3, servers.getValue("user-ann@example.com").open(1, now).pull(0, 10).events.size)
    }

    @Test fun anotherPersonAfterACleanEndStartsFromAnEmptyComputer() {
        account.signInDev("ann@example.com")
        answer()
        account.sync()
        sessions.clear()
        account.sync()
        assertIs<SyncResult.Synced>(account.signInDev("bob@example.com"))
        assertEquals(0, storage.journal.all().size, "Ann's answers were all saved: nothing of hers stays")
        assertEquals("bob@example.com", account.current()!!.email)
    }

    @Test fun anotherPersonIsAskedWhenThePreviousOnesAnswersWereNeverSent() {
        account.signInDev("ann@example.com")
        sessions.clear()
        answer(); answer()
        account.sync()
        val asked = assertIs<SyncResult.OtherAccount>(account.signInDev("bob@example.com"))
        assertEquals(SyncResult.OtherAccount("ann@example.com", 2), asked)
        assertEquals(2, storage.journal.all().size, "nothing was touched")
        assertNull(account.current())
        assertEquals(0, servers.getValue("user-bob@example.com").open(1, now).pull(0, 10).events.size, "and nothing went to Bob")
        account.signInAgainAsPrevious()
        assertEquals(2, account.unsent())
        assertIs<SyncResult.Synced>(account.signInDev("ann@example.com"))
        assertEquals(0, account.unsent())
    }

    @Test fun chosingTheNewAccountDeletesThePreviousOnesUnsentAnswers() {
        account.signInDev("ann@example.com")
        sessions.clear()
        answer()
        account.sync()
        assertIs<SyncResult.OtherAccount>(account.signInDev("bob@example.com"))
        assertIs<SyncResult.Synced>(account.discardAndContinue())
        assertEquals(0, storage.journal.all().size)
        assertEquals("bob@example.com", account.current()!!.email)
    }

    @Test fun startingOverFromTheSignInScreenClearsTheComputer() {
        account.signInDev("ann@example.com")
        sessions.clear()
        answer()
        account.sync()
        account.discardLocalData()
        assertEquals(0, account.unsent())
        assertNull(account.previousEmail())
    }

    @Test fun signingOutEverywhereEndsAllSessionsAfterSaving() {
        account.signInDev("ann@example.com")
        answer()
        assertEquals(SignOutResult.Done, account.signOutEverywhere())
        assertNull(account.current())
        assertTrue(sessions.isEmpty())
        assertEquals(0, storage.journal.all().size)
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
