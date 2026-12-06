package com.polylingy.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.polylingy.client.AccountApi
import com.polylingy.client.AccountSession
import com.polylingy.client.DeviceSession
import com.polylingy.core.sync.ClockSkewException
import com.polylingy.core.sync.InMemorySyncServer
import com.polylingy.core.sync.SyncServer
import com.polylingy.core.sync.SyncSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

// The avatar in the top bar: a guest, signing in, the menu, devices, problems (docs/i4-design-decisions.md, round 1 and 2).
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class AccountUiTest {
    private class FakeApi : AccountApi {
        val devices = mutableListOf(DeviceSession("me", "This computer", Instant.parse("2026-01-15T08:00:00Z"), true), DeviceSession("phone", "Pixel 8", Instant.parse("2026-01-15T06:00:00Z"), false))
        var signOutEverywhereCalled = false
        override fun signInDev(email: String, deviceId: Uuid, deviceName: String) = AccountSession("user-${email.lowercase()}", "token-${email.lowercase()}", email.lowercase())
        var googleTokens = mutableListOf<String>()
        override fun signInWithGoogle(idToken: String, deviceId: Uuid, deviceName: String): AccountSession {
            googleTokens += idToken
            return AccountSession("user-2", "token-2", "ana@gmail.com")
        }
        override fun devices(token: String) = devices.toList()
        override fun revoke(token: String, sessionId: String) { devices.removeAll { it.id == sessionId } }
        override fun signOutEverywhere(token: String) { signOutEverywhereCalled = true }
    }

    private val fromSources = "from sources"

    /** Signs in on the sign-in screen with a test address (the run from the sources offers it). */
    private fun AppHarness.signIn(email: String = "alexey@gmail.com") {
        test.onNode(hasSetTextAction()).performTextInput(email)
        test.onNodeWithText("Sign in").performClick()
        test.waitUntil(timeoutMillis = 5_000) { test.hasDescribed("Account: $email") }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.hasDescribed(d: String) = onAllNodes(hasContentDescription(d)).fetchSemanticsNodes().isNotEmpty()

    @Test fun aGuestSeesADashedAvatarAndAnOfferOnClick() = appTest(seed = { it.seedSample() }) {
        test.onNodeWithContentDescription("Account: not signed in").assertIsDisplayed()
        screenshot("account-guest-bar")
        test.onNodeWithContentDescription("Account: not signed in").performClick()
        text("Keep your progress on every device").assertIsDisplayed()
        click("Continue with Google")
        text("Signing in with Google isn't set up yet.").assertIsDisplayed()
        screenshot("account-guest-menu")
    }

    @Test fun aRunFromTheSourcesSignsInWithATestAddressAndTheMenuShowsTheState() {
        val api = FakeApi()
        val server = InMemorySyncServer(com.polylingy.app.MovableClock().let { c -> com.polylingy.core.ports.Clock { c.now() } })
        appTest(seed = { it.seedSample() }, buildNote = fromSources, accountApi = api, serverFor = { server }) {
            text("Welcome to Polylingy").assertIsDisplayed()
            text("Sign in to start. Your courses and progress are kept in your account.").assertIsDisplayed()
            screenshot("gate-welcome")
            signIn()
            assertEquals("alexey@gmail.com", container.account.current()!!.email)
            test.onNodeWithContentDescription("Account: alexey@gmail.com").performClick()
            text("alexey@gmail.com").assertIsDisplayed()
            text("Synced just now").assertIsDisplayed()
            screenshot("account-signed-in-menu")
            click("Devices")
            text("Pixel 8").assertIsDisplayed()
            text("This device").assertIsDisplayed()
            screenshot("account-devices")
            click("Close")
        }
    }

    private fun answer(h: AppHarness) = h.container.storage.journal.append(
        com.polylingy.core.journal.EventEnvelope(
            Uuid.random(), h.container.storage.deviceId, com.polylingy.core.journal.ZonedInstant(h.clock.now().instant, kotlinx.datetime.TimeZone.UTC),
            event = com.polylingy.core.journal.AnswerSubmitted(Uuid.random(), Uuid.random(), Uuid.random(), 1, com.polylingy.content.Response.Blanks(listOf("x")), listOf(com.polylingy.content.ItemResult.CORRECT)),
        ),
    )

    @Test fun signingOutAsksSavesTheAnswersThenClearsTheComputerAndShowsTheSignInScreen() {
        val api = FakeApi()
        appTest(seed = { it.seedSample() }, buildNote = fromSources, accountApi = api, serverFor = { InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } }) }) {
            signIn()
            test.onNodeWithContentDescription("Account: alexey@gmail.com").performClick()
            click("Sign out")
            text("Sign out of alexey@gmail.com?").assertIsDisplayed()
            text("Everything is saved to your account.").assertIsDisplayed()
            screenshot("signout-confirm")
            click("Sign out")
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("Welcome to Polylingy").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(0, container.storage.courses.all().size)
            assertEquals(emptyList(), container.storage.journal.all())
            assertEquals(1, api.devices.size, "this device's session was ended")
        }
    }

    @Test fun signingOutWithoutAConnectionIsRefusedAndNothingIsCleared() {
        val api = FakeApi()
        var online = true
        val server = InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } })
        appTest(seed = { it.seedSample() }, buildNote = fromSources, accountApi = api, serverFor = { if (online) server else throw com.polylingy.client.AccountException(true, "offline") }) {
            signIn()
            answer(this); answer(this)
            online = false
            test.onNodeWithContentDescription("Account: alexey@gmail.com").performClick()
            click("Sign out")
            text("2 answers will be saved to your account first.").assertIsDisplayed()
            screenshot("signout-unsent")
            click("Sign out")
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("Can't sign out yet").fetchSemanticsNodes().isNotEmpty() }
            screenshot("signout-blocked")
            click("Close")
            assertEquals("alexey@gmail.com", container.account.current()!!.email)
            assertEquals(2, container.storage.journal.all().size)
            // The menu itself says the same and keeps the row off.
            test.onNodeWithContentDescription("Account: alexey@gmail.com").performClick()
            text("2 answers are not in your account yet. Sign out is off until they are sent; it turns on by itself when the connection is back.").assertIsDisplayed()
            screenshot("signout-off-in-menu")
            online = true
        }
    }

    @Test fun whenTheSessionEndsOnAnotherDeviceTheSignInScreenKeepsTheAnswersAndSavesThemOnSigningInAgain() {
        val api = FakeApi()
        val server = InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } })
        var alive = true
        appTest(seed = { it.seedSample() }, buildNote = fromSources, accountApi = api, serverFor = { if (alive) server else throw com.polylingy.client.SyncHttpException(401, "HTTP 401") }) {
            signIn()
            for (i in 1..18) answer(this)
            alive = false
            container.accountController.syncNow()
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("Sign in again").fetchSemanticsNodes().isNotEmpty() }
            text("You were signed out on another device. 18 answers on this computer are not saved to your account yet. Sign in as alexey@gmail.com and they will be saved.").assertIsDisplayed()
            screenshot("gate-session-ended")
            assertEquals(18, container.storage.journal.all().size)
            alive = true
            signIn()
            test.waitUntil(timeoutMillis = 5_000) { test.hasDescribed("Account: alexey@gmail.com") }
            assertEquals(0, container.storage.unsentCount())
        }
    }

    @Test fun anotherPersonSigningInOnAComputerWithUnsentAnswersIsAskedWhatToDo() {
        val api = FakeApi()
        val server = InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } })
        var alive = true
        appTest(seed = { it.seedSample() }, buildNote = fromSources, accountApi = api, serverFor = { if (alive) server else throw com.polylingy.client.SyncHttpException(401, "HTTP 401") }) {
            signIn("alexey@gmail.com")
            answer(this)
            alive = false
            container.accountController.syncNow()
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("Sign in again").fetchSemanticsNodes().isNotEmpty() }
            alive = true
            test.onNode(hasSetTextAction()).performTextInput("maria@gmail.com")
            test.onNodeWithText("Sign in").performClick()
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("These answers belong to alexey@gmail.com").fetchSemanticsNodes().isNotEmpty() }
            screenshot("gate-other-account")
            click("Discard them")
            test.waitUntil(timeoutMillis = 5_000) { test.hasDescribed("Account: maria@gmail.com") }
            assertEquals(0, container.storage.unsentCount())
        }
    }

    @Test fun aWrongClockShowsAProblemInTheMenuAndAnOrangeDot() {
        val api = FakeApi()
        val skewed = object : SyncServer {
            override fun open(protocol: Int, clientNow: Instant): SyncSession = throw ClockSkewException(clientNow - 9.minutes, 9.minutes)
        }
        appTest(seed = { it.seedSample() }, buildNote = fromSources, accountApi = api, serverFor = { skewed }) {
            signIn()
            test.onNodeWithContentDescription("Account: alexey@gmail.com").performClick()
            text("Can't sync").assertIsDisplayed()
            text("The clock on this computer is 9 minutes off. Fix the time and it will sync by itself.").assertIsDisplayed()
            text("Retry").assertIsDisplayed()
            screenshot("account-problem-clock")
        }
    }

    @Test fun anInstalledAppWithoutAServerSaysSoWhenSigningInIsTried() = appTest(seed = { it.seedSample() }) {
        test.onNodeWithContentDescription("Account: not signed in").performClick()
        click("Continue with Google")
        text("Signing in with Google isn't set up yet.").assertIsDisplayed()
    }

    @Test fun signingInOnADeviceThatLacksALibraryCourseAddsItAndSaysSo() {
        val api = FakeApi()
        val server = InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } })
        val id = Uuid.random()
        server.publish(
            com.polylingy.core.sync.PublishedCourse(
                id, 1, "h", com.polylingy.core.content.AppVersion(0, 8, 11),
                """{ "id": "$id", "name": "Spanish Basics", "version": 1, "topics": [ { "title": "Greetings", "exercises": [ { "type": "gaps", "items": [ { "text": "{{Hola}}" } ] } ] } ] }""",
            ),
        )
        val clock = com.polylingy.app.MovableClock().let { c -> com.polylingy.core.ports.Clock { c.now() } }
        server.open(1, clock.now().instant).putMyCourse(com.polylingy.core.sync.MyCourseEntry(id, true, clock.now().instant))
        appTest(buildNote = fromSources, accountApi = api, serverFor = { server }) {
            signIn()
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("“Spanish Basics” was added from your library.").fetchSemanticsNodes().isNotEmpty() }
            text("Spanish Basics").assertIsDisplayed()
            text("“Spanish Basics” was added from your library.").assertIsDisplayed()
            screenshot("sync-notice")
            click("OK")
            text("Synced").assertDoesNotExist()
        }
    }

    @Test fun continueWithGoogleSignsInWithTheTokenFromTheBrowser() {
        val api = FakeApi()
        val server = InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } })
        appTest(accountApi = api, serverFor = { server }, googleSignIn = com.polylingy.client.GoogleSignIn { "google-id-token" }) {
            click("Continue with Google")
            test.waitUntil(timeoutMillis = 5_000) { test.hasDescribed("Account: ana@gmail.com") }
            assertEquals(listOf("google-id-token"), api.googleTokens)
        }
    }

    @Test fun whileTheBrowserIsOpenTheScreenWaitsAndCancelBringsTheButtonBack() {
        val api = FakeApi()
        val started = java.util.concurrent.CountDownLatch(1)
        appTest(accountApi = api, googleSignIn = com.polylingy.client.GoogleSignIn { started.countDown(); Thread.sleep(60_000); "never" }) {
            click("Continue with Google")
            text("Finish signing in in your browser…").assertIsDisplayed()
            screenshot("account-google-waiting")
            click("Cancel")
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("Continue with Google").fetchSemanticsNodes().isNotEmpty() }
            text("Finish signing in in your browser…").assertDoesNotExist()
            assertEquals(emptyList(), api.googleTokens)
        }
    }

    @Test fun whenGoogleRefusesTheReasonIsShownOnTheScreen() {
        appTest(accountApi = FakeApi(), googleSignIn = com.polylingy.client.GoogleSignIn { throw com.polylingy.client.AccountException(false, "Sign-in was cancelled.") }) {
            click("Continue with Google")
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("Sign-in was cancelled.").fetchSemanticsNodes().isNotEmpty() }
            screenshot("account-google-refused")
        }
    }
}
