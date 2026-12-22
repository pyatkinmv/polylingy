package com.polylingy.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import kotlin.test.Test
import kotlin.test.assertEquals

// On a phone (a window under 600 dp) the Check / Next control is a floating button at the bottom right that shows only when there is something to do.
class PhoneCheckStripUiTest {
    private val course = """{ "name": "Grammar",
        "rules": { "mastery": { "type": "consecutive", "learning": 1, "review": 1 } },
        "units": [ { "title": "Unit", "topics": [
          { "title": "Now", "exercises": [ { "type": "gaps", "instruction": "Complete the sentences.",
            "items": [ { "text": "Somebody {{is singing}}[[sing]]." } ] } ] } ] } ] }"""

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
    }
}
