package com.polylingy.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import kotlin.test.Test
import kotlin.test.assertEquals

// On a phone (a window under 600 dp) the Check / Next control is a floating button at the bottom right that shows only when there is something to do.
class PhoneCheckStripUiTest {
    private val course = """{ "name": "Grammar",
        "rules": { "mastery": { "type": "consecutive", "learning": 1, "review": 1 } },
        "units": [ { "title": "Unit", "topics": [
          { "title": "Now", "exercises": [ { "type": "gaps", "instruction": "Complete the sentences.",
            "items": [ { "text": "Somebody {{is singing}}[[sing]]." } ] } ] },
          { "title": "Later", "exercises": [ { "type": "gaps", "instruction": "Second one.", "items": [ { "text": "She {{works}} here." } ] } ] } ] } ] }"""

    @Test fun theStripAppearsOnlyWhenTheAnswerIsCompleteAndThenOffersNext() = appTest({ it.seedCourse(course) }, width = 393, height = 800) {
        click("Grammar")
        click("Unit")
        click("Continue →")
        text("Complete the sentences.").assertIsDisplayed()
        assertEquals(0, test.onAllNodesWithText("Check").fetchSemanticsNodes().size)
        screenshot("phone-strip-empty")
        fill(1, "is singing")
        text("Check").assertIsDisplayed()
        screenshot("phone-strip-ready")
        click("Check")
        test.onNode(androidx.compose.ui.test.hasContentDescription("Next")).assertIsDisplayed()
        screenshot("phone-strip-checked")
        // Going on: the leaving arrow must stay an arrow while it fades, never turn into "Check" (the next exercise has no outcome yet).
        test.mainClock.autoAdvance = false
        test.onNode(androidx.compose.ui.test.hasContentDescription("Next")).performClick()
        test.mainClock.advanceTimeBy(60)
        assertEquals(0, test.onAllNodesWithText("Check").fetchSemanticsNodes().size)
        test.mainClock.autoAdvance = true
        test.waitForIdle()
        text("Second one.").assertIsDisplayed()
    }
}
