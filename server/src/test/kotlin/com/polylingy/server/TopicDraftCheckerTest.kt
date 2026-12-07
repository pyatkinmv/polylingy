package com.polylingy.server

import com.polylingy.server.ai.TopicDraftChecker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** What the server accepts of the model's answer, without a database: the checks of the import and the ones the model is known to need. */
class TopicDraftCheckerTest {
    private val now = Instant.parse("2026-12-07T10:00:00Z")

    private fun topic(vararg exercises: String) =
        """{ "title": "Since or for?", "explanation": { "format": "blocks", "blocks": [ { "type": "text", "text": "Use **since** for a point in time." } ] },
             "exercises": [ ${exercises.joinToString(",")} ] }"""

    private val gaps = """{ "type": "gaps", "instruction": "Complete.", "items": [ { "text": "She has worked here {{since}} 2019." } ] }"""
    private val choice = """{ "type": "choice", "instruction": "Choose.", "items": [ { "text": "I have lived here {{for}} years.", "options": ["for", "since"] } ] }"""
    private val order = """{ "type": "order", "instruction": "Order.", "items": [ { "answer": "We have waited since noon." } ] }"""

    @Test fun aGoodTopicPassesAndAShortOneIsWarnedAbout() {
        val checked = TopicDraftChecker.check(topic(gaps, choice, order), now)
        assertNotNull(checked.topic)
        assertEquals(emptyList(), checked.problems)
        assertEquals(listOf("only 3 exercises"), checked.warnings)
    }

    @Test fun eightExercisesNeedNoWarning() {
        assertEquals(emptyList(), TopicDraftChecker.check(topic(*Array(8) { gaps }), now).warnings)
    }

    @Test fun tooFewExercisesAreAProblem() {
        val checked = TopicDraftChecker.check(topic(gaps, choice), now)
        assertNull(checked.topic)
        assertTrue(checked.problems.single().startsWith("exercises: there must be at least 3"))
    }

    @Test fun whatTheImportRefusesIsRefusedWithTheTopicsOwnPath() {
        val twin = """{ "type": "match", "instruction": "Match.", "pairs": [ ["She has worked", "since 2019."], ["She has worked", "for years."] ] }"""
        val checked = TopicDraftChecker.check(topic(gaps, choice, twin), now)
        assertNull(checked.topic)
        assertTrue(checked.problems.single().startsWith("topic.exercises[2]"), checked.problems.toString())
    }

    @Test fun anAlternativeWrittenOutsideItsBracesIsCaught() {
        val broken = """{ "type": "gaps", "instruction": "Complete.", "items": [ { "text": "If she {{had seen}}|'d seen[[see]] the sign, she would have stopped." } ] }"""
        val checked = TopicDraftChecker.check(topic(gaps, choice, broken), now)
        assertNull(checked.topic)
        assertTrue(checked.problems.single().contains("topic.exercises[2].items[0].text"), checked.problems.toString())
    }

    @Test fun aChoiceWithOptionsKeepsItsOptionsOutOfTheText() {
        val inline = """{ "type": "choice", "instruction": "Choose.", "items": [ { "text": "I {{would have applied}}|would apply|had applied.", "options": ["would have applied", "would apply"] } ] }"""
        val checked = TopicDraftChecker.check(topic(gaps, choice, inline), now)
        assertNull(checked.topic)
        assertTrue(checked.problems.any { it.contains("options go in the options list") }, checked.problems.toString())
    }

    @Test fun anAnswerThatIsNotAnObjectIsAProblemNotACrash() {
        assertEquals(listOf("the answer is not valid JSON"), TopicDraftChecker.check("Sure! Here is your topic", now).problems)
        assertEquals(listOf("the answer is not a JSON object"), TopicDraftChecker.check("[1, 2]", now).problems)
    }
}
