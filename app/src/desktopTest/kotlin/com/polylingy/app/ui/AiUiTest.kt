package com.polylingy.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.polylingy.app.ai.MakerPhase
import com.polylingy.app.ai.SelectionMenu
import com.polylingy.client.AccountApi
import com.polylingy.client.AccountSession
import com.polylingy.client.AiApi
import com.polylingy.client.AiException
import com.polylingy.client.AiPreset
import com.polylingy.client.AiProblem
import com.polylingy.client.CatalogApi
import com.polylingy.client.CatalogEntry
import com.polylingy.client.DeviceSession
import com.polylingy.client.TopicAdded
import com.polylingy.client.TopicDraftQuery
import com.polylingy.client.TopicDraftReply
import com.polylingy.core.content.AppVersion
import com.polylingy.core.sync.InMemorySyncServer
import com.polylingy.core.sync.PublishedCourse
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

// "Make a topic": the item of the right-click menu, the form with "Will be added to", the waiting, the draft page, adding to the course and
// what is said when something fails (docs/ai-topic-design.md). The menu itself is the platform's and needs a manual check.
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
class AiUiTest {
    private val courseId = Uuid.random()
    private val unitA = Uuid.random()
    private val unitB = Uuid.random()
    private val newTopic = Uuid.random()

    private fun courseJson(version: Int, withNew: Boolean) = """{ "id": "$courseId", "name": "Grammar in Use", "version": $version, "units": [
        { "id": "$unitA", "title": "Present continuous: things happening now and around now", "topics": [ { "id": "${Uuid.random()}", "title": "Questions", "exercises": [
          { "id": "${Uuid.random()}", "type": "choice", "items": [ { "text": "What {{are you doing}}?", "options": ["do you do", "are you doing"] } ] } ] } ] },
        { "id": "$unitB", "title": "Past simple", "topics": [ { "id": "${Uuid.random()}", "title": "Regular verbs", "exercises": [
          { "id": "${Uuid.random()}", "type": "gaps", "items": [ { "text": "I {{worked}} there." } ] } ] }
          ${if (withNew) """, { "id": "$newTopic", "title": "Chosen title", "exercises": [ { "id": "${Uuid.random()}", "type": "gaps", "items": [ { "text": "She {{is reading}}." } ] } ] }""" else ""} ] } ] }"""

    private val topic = """{ "title": "Things happening now",
        "explanation": { "format": "blocks", "blocks": [ { "type": "text", "text": "Use **am / is / are + -ing** for what is happening now." } ] },
        "exercises": [
          { "type": "gaps", "instruction": "Complete the sentences.", "items": [ { "text": "Listen! Somebody {{is singing}}." } ] },
          { "type": "choice", "items": [ { "text": "She {{is reading}} now.", "options": ["reads", "is reading"] } ] } ] }"""

    private class FakeAccounts : AccountApi {
        override fun signInDev(email: String, deviceId: Uuid, deviceName: String) = AccountSession("u", "token", email)
        override fun signInWithGoogle(idToken: String, deviceId: Uuid, deviceName: String) = AccountSession("u", "token", "a@b.c")
        override fun devices(token: String) = listOf(DeviceSession("me", "This computer", Instant.parse("2026-01-15T08:00:00Z"), true))
        override fun revoke(token: String, sessionId: String) {}
        override fun signOutEverywhere(token: String) {}
    }

    /** The server: the catalog (what version the course is) and the AI. A request waits at [gate] until it is opened. */
    private inner class Server : CatalogApi, AiApi {
        var latest = PublishedCourse(courseId, 1, "h1", AppVersion(0, 8, 11), courseJson(1, false))
        val queries = mutableListOf<TopicDraftQuery>()
        val added = mutableListOf<String>()
        var gate = CountDownLatch(0)
        var failWith: AiProblem? = null
        override fun list() = listOf(CatalogEntry(courseId, "Grammar in Use", latest.version, AppVersion(0, 8, 11)))
        override fun course(id: Uuid) = latest
        override fun files(id: Uuid, progress: (Float) -> Unit): Map<String, ByteArray> = emptyMap()
        override fun presets(token: String) = listOf(
            AiPreset("grammar", "Grammar topic", "Makes a topic about one grammar point, with 6 to 10 exercises."),
            AiPreset("words", "Close words", "Contrasts a few similar words."),
        )
        override fun topicDraft(token: String, query: TopicDraftQuery): TopicDraftReply {
            queries += query
            gate.await(20, TimeUnit.SECONDS)
            failWith?.let { throw AiException(it) }
            return TopicDraftReply(topic, listOf("only 2 exercises"), 17)
        }
        override fun addTopic(token: String, courseId: Uuid, unitId: Uuid?, baseHash: String, topicJson: String): TopicAdded {
            if (baseHash != latest.hash) throw AiException(AiProblem.COURSE_CHANGED)
            added += "$unitId $topicJson"
            latest = PublishedCourse(courseId, 2, "h2", AppVersion(0, 8, 11), courseJson(2, true))
            return TopicAdded(2, "h2", newTopic)
        }
    }

    /** Stands in for the platform's menu: remembers what the menu would call when "Make a topic" is picked. */
    private class FakeMenu : SelectionMenu {
        var onMake: ((String) -> Unit)? = null
        @Composable override fun Provide(onMake: ((String) -> Unit)?, content: @Composable () -> Unit) { this.onMake = onMake; content() }
    }

    private fun AppHarness.signIn() {
        test.onNode(hasSetTextAction()).performTextInput("alexey@gmail.com")
        test.onNodeWithText("Sign in").performClick()
        test.waitUntil(timeoutMillis = 5_000) { test.onAllNodes(hasContentDescription("Account: alexey@gmail.com")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun AppHarness.waitFor(t: String) = test.waitUntil(timeoutMillis = 10_000) { test.onAllNodes(hasText(t)).fetchSemanticsNodes().isNotEmpty() }

    // The item lives where text is read: the theory and the exercises (not the course page).
    private fun AppHarness.openCourse() { click("Grammar in Use"); click("Present continuous: things happening now and around now"); click("Continue →"); test.waitForIdle() }

    private val seed: (com.polylingy.app.AppContainer) -> Unit = { it.seedCourse(courseJson(1, false)) }

    private fun harness(server: Server, menu: FakeMenu, block: AppHarness.() -> Unit) {
        val sync = InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } })
        appTest(seed, buildNote = "from sources", accountApi = FakeAccounts(), serverFor = { sync }, catalogApi = server, aiApi = server, selectionMenu = menu, height = 900, block = block)
    }

    @Test fun aTopicIsMadeFromASelectionAndAddedToTheChosenUnitThenOpenShowsIt() {
        val server = Server().also { it.gate = CountDownLatch(1) }
        val menu = FakeMenu()
        harness(server, menu) {
            signIn(); openCourse()
            // Picking "Make a topic" in the menu of a selection opens the form with that text.
            menu.onMake!!("am / is / are + -ing for what is happening now")
            waitFor("Make the topic")
            test.onNodeWithTag("ai-course").assertIsDisplayed(); test.onNodeWithTag("ai-unit").assertIsDisplayed()
            // A long name is cut inside its button; the arrow after it stays.
            test.onNodeWithTag("ai-unit").assertTextContains("▾", substring = true)
            // The preset is chosen from a list, with its description under it.
            test.onNodeWithTag("ai-preset").assertTextContains("Grammar topic")
            text("Makes a topic about one grammar point, with 6 to 10 exercises.").assertIsDisplayed()
            screenshot("ai-form-with-units")
            test.onNodeWithTag("ai-preset").performClick(); click("Close words")
            test.onNodeWithTag("ai-preset").assertTextContains("Close words")
            text("Contrasts a few similar words.").assertIsDisplayed()
            screenshot("ai-form-preset-chosen")
            test.onNodeWithTag("ai-unit").performClick(); click("Past simple")
            test.onNodeWithTag("ai-unit").assertTextContains("Past simple")
            click("Make the topic")
            test.onNodeWithTag("ai-waiting").assertIsDisplayed()
            text("Sending your text…").assertIsDisplayed()
            screenshot("ai-waiting")
            test.mainClock.advanceTimeBy(3_000)
            text("The AI is writing the topic and its exercises. This usually takes 5–10 seconds.").assertIsDisplayed()
            server.gate.countDown()
            waitFor("Topic title")
            assertEquals(unitB, server.queries.single().unitId)
            assertEquals("words", server.queries.single().presetId)
            text("• only 2 exercises").assertIsDisplayed()
            text("Grammar in Use › Past simple").assertIsDisplayed()
            screenshot("ai-draft")

            // The title can be changed; another draft goes with the note.
            test.onNodeWithTag("ai-title").performTextClearance(); test.onNodeWithTag("ai-title").performTextInput("Chosen title")
            test.onNodeWithTag("ai-note").performTextInput("make it easier")
            server.gate = CountDownLatch(1)
            click("Make another draft")
            waitFor("Making another draft")
            screenshot("ai-draft-waiting")
            server.gate.countDown()
            test.waitUntil(timeoutMillis = 10_000) { server.queries.size == 2 }
            assertEquals("make it easier", server.queries[1].previousNote)
            test.waitUntil(timeoutMillis = 10_000) { container.topicMaker.state.value.phase == MakerPhase.Draft }

            click("Add to course")
            test.waitUntil(timeoutMillis = 10_000) { container.topicMaker.saved.value != null }
            test.waitForIdle()
            assertTrue("\"title\":\"Chosen title\"" in server.added.single() && server.added.single().startsWith("$unitB "), server.added.single())
            assertEquals(2, container.storage.courses.get(courseId)!!.version)
            test.onNodeWithTag("ai-saved").assertIsDisplayed()
            text("Topic “Chosen title” added to Grammar in Use › Past simple.").assertIsDisplayed()
            screenshot("ai-saved")
            click("Open")
            waitFor("Chosen title")
            assertNull(container.topicMaker.saved.value)
        }
    }

    @Test fun whenTheAiFailsTheFormSaysSoInEnglishAndKeepsTheText() {
        val server = Server().also { it.failWith = AiProblem.QUOTA }
        val menu = FakeMenu()
        harness(server, menu) {
            signIn(); openCourse()
            menu.onMake!!("am / is / are + -ing")
            waitFor("Make the topic")
            click("Make the topic")
            waitFor(AiProblem.QUOTA.message)
            screenshot("ai-failed")
            text("Make the topic").assertIsEnabled()
        }
    }

    @Test fun aCourseThatIsNewerOnTheServerIsToldToBeUpdatedFirstAndNothingIsAdded() {
        val server = Server()
        val menu = FakeMenu()
        harness(server, menu) {
            signIn(); openCourse()
            menu.onMake!!("am / is / are + -ing")
            waitFor("Make the topic"); click("Make the topic")
            waitFor("Topic title")
            server.latest = PublishedCourse(courseId, 2, "h2", AppVersion(0, 8, 11), courseJson(2, false))
            click("Add to course")
            waitFor(AiProblem.COURSE_CHANGED.message)
            screenshot("ai-course-changed")
            assertEquals(emptyList(), server.added)
            assertEquals(1, container.storage.courses.get(courseId)!!.version)
        }
    }

    @Test fun withoutAConnectionTheMenuHasNoItem() {
        var online = true
        val server = Server()
        val menu = FakeMenu()
        val sync = InMemorySyncServer(com.polylingy.core.ports.Clock { com.polylingy.app.MovableClock().let { c -> c.now() } })
        appTest(seed, buildNote = "from sources", accountApi = FakeAccounts(), serverFor = { if (online) sync else throw com.polylingy.client.AccountException(true, "offline") }, catalogApi = server, aiApi = server, selectionMenu = menu, height = 900) {
            signIn(); openCourse()
            assertNotNull(menu.onMake, "online: offered")
            online = false
            container.accountController.syncNow()
            test.waitUntil(timeoutMillis = 5_000) { container.accountController.state.value.problem is com.polylingy.client.SyncResult.Offline }
            test.waitForIdle()
            assertNull(menu.onMake, "offline: no item, only Copy")
        }
    }

    @Test fun withoutAServerThereIsNoItem() {
        val menu = FakeMenu()
        appTest(seed, selectionMenu = menu, height = 900) {
            openCourse()
            assertNull(menu.onMake)
        }
    }
}
