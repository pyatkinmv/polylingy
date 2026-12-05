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
        override fun signInDev(email: String, deviceId: Uuid, deviceName: String) = AccountSession("user-1", "token", email.lowercase())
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

    private fun AppHarness.signIn(email: String = "alexey@gmail.com") {
        test.onNodeWithContentDescription("Account: not signed in").performClick()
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
            click("Sign out")
            test.waitUntil(timeoutMillis = 5_000) { api.devices.size == 1 }
            click("Close")
        }
    }

    @Test fun signingOutLeavesTheCoursesAndShowsTheGuestAvatarAgain() {
        val api = FakeApi()
        appTest(seed = { it.seedSample() }, buildNote = fromSources, accountApi = api, serverFor = { InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } }) }) {
            signIn()
            test.onNodeWithContentDescription("Account: alexey@gmail.com").performClick()
            click("Sign out")
            test.waitUntil(timeoutMillis = 5_000) { test.hasDescribed("Account: not signed in") }
            text("English Grammar Sampler").assertIsDisplayed()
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
            text("No courses yet").assertIsDisplayed()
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
            test.onNodeWithContentDescription("Account: not signed in").performClick()
            click("Continue with Google")
            test.waitUntil(timeoutMillis = 5_000) { test.hasDescribed("Account: ana@gmail.com") }
            assertEquals(listOf("google-id-token"), api.googleTokens)
        }
    }

    @Test fun whileTheBrowserIsOpenTheMenuWaitsAndCancelBringsTheButtonBack() {
        val api = FakeApi()
        val started = java.util.concurrent.CountDownLatch(1)
        appTest(accountApi = api, googleSignIn = com.polylingy.client.GoogleSignIn { started.countDown(); Thread.sleep(60_000); "never" }) {
            test.onNodeWithContentDescription("Account: not signed in").performClick()
            click("Continue with Google")
            text("Finish signing in in your browser…").assertIsDisplayed()
            screenshot("account-google-waiting")
            click("Cancel")
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("Continue with Google").fetchSemanticsNodes().isNotEmpty() }
            text("Finish signing in in your browser…").assertDoesNotExist()
            assertEquals(emptyList(), api.googleTokens)
        }
    }

    @Test fun whenGoogleRefusesTheReasonIsShownInTheMenu() {
        appTest(googleSignIn = com.polylingy.client.GoogleSignIn { throw com.polylingy.client.AccountException(false, "Sign-in was cancelled.") }) {
            test.onNodeWithContentDescription("Account: not signed in").performClick()
            click("Continue with Google")
            test.waitUntil(timeoutMillis = 5_000) { test.onAllNodesWithText("Sign-in was cancelled.").fetchSemanticsNodes().isNotEmpty() }
            screenshot("account-google-refused")
        }
    }
}
