package com.polylingy.app.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import com.polylingy.app.AppContainer
import com.polylingy.content.Response
import kotlin.test.Test
import kotlin.test.assertEquals

// The admin page of one topic, a page too high for one element (a whole unit), the thin scrollbar and Enter on an exercise; see docs/testing.md.
class AdminTopicScrollEnterUiTest {
    private val course = """{ "formatVersion": 1, "name": "English Usage",
        "rules": { "mastery": { "type": "consecutive", "learning": 1, "review": 1 }, "picker": { "type": "conveyor", "newPerDay": 2 } },
        "units": [
          { "title": "Conditionals", "topics": [
              { "title": "Second vs. Third", "explanation": { "format": "blocks", "blocks": [ { "type": "text", "text": "The topic rule." } ] },
                "exercises": [
                  { "type": "gaps", "instruction": "Complete the sentences.", "items": [ { "text": "I {{walk}}[[walk]] home." } ] },
                  { "type": "gaps", "instruction": "Complete the sentences.", "items": [ { "text": "She {{runs}}[[run]] daily." } ] } ] },
              { "title": "Zero vs. First", "exercises": [ { "type": "gaps", "items": [ { "text": "We {{swim}}." } ] } ] } ] } ] }"""

    /** Both topics are begun and passed with one right answer each, so their pages are topic pages ("Done for now"). */
    private val passed: (AppContainer) -> Unit = { container ->
        val c = container.seedCourse(course)
        for (topic in c.allTopics.take(2)) {
            val e = topic.exercises.first()
            val answer = ((e as com.polylingy.content.Exercise.Gaps).items.single().text.blanks.single().answer)
            container.study.answer(c.id, topic.id, e.id, Response.Blanks(listOf(answer)))
        }
    }

    @Test fun theAdminPageOfATopicShowsOnlyThatTopicAndItsTheoryOnce() = appTest(passed, height = 1000) {
        val recorded = container.storage.journal.all().size
        click("English Usage")
        click("Conditionals")
        click("Second vs. Third")
        text("Done for now").assertIsDisplayed()
        click("Admin")
        test.onNodeWithText("The theory and every exercise of the topic on one page.", substring = true).assertIsDisplayed()
        assertEquals(2, test.onAllNodesWithText("Complete the sentences.").fetchSemanticsNodes().size, "both exercises of the topic are on the page")
        assertEquals(1, test.onAllNodesWithText("The topic rule.").fetchSemanticsNodes().size, "the topic's theory is shown once, above the exercises")
        assertEquals(0, test.onAllNodesWithText("Zero vs. First").fetchSemanticsNodes().size, "the other topics of the unit are not on the page")
        screenshot("admin-topic")
        assertEquals(recorded, container.storage.journal.all().size, "nothing is recorded on the admin page")
    }

    private val huge = """{ "formatVersion": 1, "name": "Huge", "units": [ { "title": "All", "topics": [ { "title": "Many", "exercises": [ ${
        (1..1500).joinToString(",") { """{ "type": "gaps", "items": [ { "text": "Number $it {{x}}." } ] }""" }
    } ] } ] } ] }"""

    @Test fun aPageTallerThanOneElementCanBeScrolledToTheEndAndHasAThinScrollbar() = appTest({ it.seedCourse(huge) }, height = 900) {
        click("Huge")
        click("All")
        click("Admin")
        text("Exercise 1 · gaps").assertIsDisplayed()
        test.onNodeWithContentDescription("Scrollbar").assertIsDisplayed()
        test.onNode(hasScrollAction()).performScrollToNode(hasText("Exercise 1500 · gaps"))
        test.waitForIdle()
        text("Exercise 1500 · gaps").assertIsDisplayed()
        screenshot("admin-scrollbar")
    }

    private val choice = """{ "formatVersion": 1, "name": "Quick",
        "rules": { "mastery": { "type": "consecutive", "learning": 1, "review": 1 } },
        "units": [ { "title": "One", "topics": [ { "title": "Forms", "exercises": [
          { "type": "choice", "instruction": "Pick the right form.", "items": [ { "text": "What {{are you doing}}?", "options": ["do you do", "are you doing"] } ] },
          { "type": "choice", "instruction": "Pick again.", "items": [ { "text": "She {{is singing}}.", "options": ["sings", "is singing"] } ] } ] } ] } ] }"""

    private fun AppHarness.pressEnter() {
        Thread.sleep(350)  // one press only: the page ignores a second Enter that comes at once, as when the key is held
        test.onRoot().performKeyInput { pressKey(Key.Enter) }
        test.waitForIdle()
    }

    @Test fun enterChecksTheAnswerAndThenGoesToTheNextExercise() = appTest({ it.seedCourse(choice) }, height = 900) {
        click("Quick")
        click("Continue →")
        val first = test.onAllNodesWithText("Pick the right form.").fetchSemanticsNodes().isNotEmpty()
        click(if (first) "are you doing" else "is singing")
        text("Check").assertIsDisplayed()
        pressEnter()
        text("Next →").assertIsDisplayed()
        text("Enter — next").assertIsDisplayed()
        screenshot("enter-checked")
        pressEnter()
        assertEquals(0, test.onAllNodesWithText("Next →").fetchSemanticsNodes().size, "the second Enter went on")
    }

    @Test fun theStudyScreenHasAnAdminButtonForTheTopicBeingStudied() = appTest({ it.seedCourse(choice) }, height = 900) {
        val recorded = container.storage.journal.all().size
        click("Quick")
        click("Continue →")
        click("Admin")
        test.onNodeWithText("The theory and every exercise of the topic on one page.", substring = true).assertIsDisplayed()
        text("Exercise 1 · choice").assertIsDisplayed()
        text("Exercise 2 · choice").assertIsDisplayed()
        screenshot("admin-from-study")
        assertEquals(recorded, container.storage.journal.all().size, "nothing is recorded on the admin page")
    }
}
