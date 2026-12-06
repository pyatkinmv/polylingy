package com.polylingy.core.content

import com.polylingy.content.Content
import com.polylingy.content.Exercise
import com.polylingy.core.content.CourseSamples.COURSE_ID
import com.polylingy.core.content.CourseSamples.EXERCISE_ID
import com.polylingy.core.content.CourseSamples.SECTION_A
import com.polylingy.core.content.CourseSamples.SECTION_B
import com.polylingy.core.content.CourseSamples.TOPIC_ID
import com.polylingy.core.content.CourseSamples.UNIT_ID
import com.polylingy.core.content.CourseSamples.flatWith
import com.polylingy.core.content.CourseSamples.flatWithExercise
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class CourseJsonTest {
    private val now = Instant.parse("2026-11-01T10:00:00Z")

    private fun read(text: String) = CourseJson.read(text, now)
    private fun problems(text: String): List<String> = assertFailsWith<CourseFormatException> { read(text) }.problems.map { it.toString() }

    // reading

    @Test fun aCourseWithUnitsIsRead() {
        val (course, warnings) = read(CourseSamples.units)
        assertEquals(emptyList(), warnings)
        assertEquals(Uuid.parse(COURSE_ID), course.id)
        assertEquals("English Grammar in Use", course.name)
        assertEquals("Units on *present* tenses.", course.description?.text)
        assertEquals("#2F6B5E", course.theme?.accent)
        assertEquals(RulesSpec(Preset.SM2, grading = GradingSpec.Threshold(0.75, typos = false)), course.rules)
        val unit = course.units.single()
        assertEquals(Uuid.parse(UNIT_ID), unit.id)
        assertEquals("I am doing", unit.subtitle?.text)
        assertIs<Content.Blocks>(unit.theory)
        assertEquals(listOf("Things happening now", "Questions"), course.allTopics.map { it.title })
        assertEquals(Uuid.parse(TOPIC_ID), unit.topics[0].id)
        assertEquals(Uuid.parse(EXERCISE_ID), unit.topics[0].exercises[0].id)
        assertIs<Exercise.Choice>(unit.topics[0].exercises[1])
        assertNull(course.minAppVersion, "a course read from a file is stamped by whoever saves it")
    }

    @Test fun importResetsTheTimesButKeepsCreatedAtAndTheVersion() {
        val course = read(CourseSamples.units.replaceFirst("{", "{ \"version\": 7, \"updatedAt\": \"2020-01-01T00:00:00Z\", \"createdAt\": \"2021-05-05T00:00:00Z\",")).course
        assertEquals(7, course.version)
        assertEquals(now, course.updatedAt)
        assertEquals(Instant.parse("2021-05-05T00:00:00Z"), course.createdAt)
        assertEquals(now, read(CourseSamples.flat).course.createdAt)
    }

    @Test fun missingIdsAreCreatedAndAllUnique() {
        val course = read(CourseSamples.flat).course
        val ids = course.ids()
        assertEquals(1 + 2 + 2, ids.size)
        assertEquals(ids.size, ids.toSet().size)
        assertNotEquals(Uuid.NIL, course.id)
    }

    @Test fun badAndRepeatedIdsAreReplaced() {
        val course = read(flatWith("""
            { "id": "$TOPIC_ID", "title": "A", "exercises": [ { "id": "$TOPIC_ID", "type": "gaps", "items": [ { "text": "{{a}}" } ] } ] },
            { "id": "not-a-uuid", "title": "B", "exercises": [ { "id": 5, "type": "gaps", "items": [ { "text": "{{b}}" } ] } ] }
        """)).course
        assertEquals(Uuid.parse(TOPIC_ID), course.topics[0].id)
        val ids = course.ids()
        assertEquals(ids.size, ids.toSet().size)
    }

    // the whole file

    @Test fun notJson() {
        val problem = problems("{ nope").single()
        assertTrue(problem.startsWith("$: not valid JSON: "), problem)
    }

    @Test fun notAnObject() = assertEquals(listOf("$: a course file must be a JSON object"), problems("[]"))

    @Test fun anUnknownFieldIsReportedWithItsFullPath() {
        val text = CourseSamples.units.replace("\"options\": [\"rains\"", "\"optoins\": [\"rains\"")
        assertEquals(listOf("units[0].topics[0].exercises[1].items[0]: Encountered an unknown key 'optoins'"), problems(text))
    }

    @Test fun allContentProblemsAreReportedAtOnce() = assertEquals(
        listOf(
            "units[0].topics[0].exercises[0].items[0].text: needs at least one blank {{…}}",
            "units[0].topics[1].exercises[0]: unknown exercise type \"dictation\"",
        ),
        problems(CourseSamples.units.replace("Somebody {{is singing}}", "Somebody sings").replace("\"type\": \"order\"", "\"type\": \"dictation\"")),
    )

    // course structure

    @Test fun courseFields() = assertEquals(
        listOf(
            "name: must not be empty",
            "description: blanks {{…}} are only allowed in exercises",
            "theme.accent: must be a colour like #2F6B5E",
        ),
        problems(flatWithExercise("""{ "type": "gaps", "items": [ { "text": "{{a}}" } ] }""")
            .replace("\"name\": \"X\"", "\"name\": \" \", \"description\": \"{{x}}\", \"theme\": { \"accent\": \"green\" }")),
    )

    @Test fun coversAreFilesOfTheArchiveAndCountAsMedia() {
        val withCovers = CourseSamples.units
            .replace("\"description\":", "\"cover\": \"images/logo.PNG\", \"description\":")
            .replace("\"subtitle\": \"I am doing\",", "\"subtitle\": \"I am doing\", \"cover\": \"images/unit-1.webp\",")
        val course = read(withCovers).course
        assertEquals("images/logo.PNG", course.cover)
        assertEquals("images/unit-1.webp", course.units.single().cover)
        assertEquals(listOf("images/logo.PNG", "images/unit-1.webp"), course.covers().map { it.second })
        assertTrue(course.media().map { it.second }.containsAll(listOf("images/logo.PNG", "images/unit-1.webp")))
        // Whatever is written is written back: the course file carries them.
        assertEquals(course.cover, read(CourseJson.write(course)).course.cover)
        assertNull(read(CourseSamples.units).course.cover)
    }

    @Test fun badCoversAreFound() = assertEquals(
        listOf(
            "cover: must be a file of the archive under images/, e.g. images/cover.png",
            "units[0].cover: must be a png, jpg or webp file",
        ),
        problems(
            CourseSamples.units
                .replace("\"description\":", "\"cover\": \"https://example.com/a.png\", \"description\":")
                .replace("\"subtitle\": \"I am doing\",", "\"subtitle\": \"I am doing\", \"cover\": \"images/unit-1.gif\","),
        ),
    )

    @Test fun nameAtMostFiftyCharacters() = assertEquals(
        listOf("name: is longer than 50 characters"),
        problems(flatWithExercise("""{ "type": "gaps", "items": [ { "text": "{{a}}" } ] }""").replace("\"X\"", "\"${"x".repeat(51)}\"")),
    )

    @Test fun unitsOrTopicsButNotBoth() {
        assertEquals(listOf("$: needs units or topics"), problems("""{ "name": "X" }"""))
        val both = CourseSamples.units.replace("\"units\": [", "\"topics\": [ { \"title\": \"T\", \"exercises\": [ { \"type\": \"gaps\", \"items\": [ { \"text\": \"{{a}}\" } ] } ] } ], \"units\": [")
        assertEquals(listOf("$: has both units and topics; a course has one or the other"), problems(both))
    }

    @Test fun unitFields() = assertEquals(
        listOf(
            "units[0].title: must not be empty",
            "units[0].subtitle: must not be empty",
            "units[0].theory.blocks: needs at least one block",
            "units[0].topics: needs at least one topic",
        ),
        problems("""{ "name": "X", "units": [ { "title": "", "subtitle": "", "theory": { "format": "blocks", "blocks": [] }, "topics": [] } ] }"""),
    )

    @Test fun topicFields() = assertEquals(
        listOf(
            "topics[0].title: must not be empty",
            "topics[0].explanation.blocks: needs at least one block",
            "topics[0].exercises: needs at least one exercise",
        ),
        problems(flatWith("""{ "title": " ", "explanation": { "format": "blocks", "blocks": [] }, "exercises": [] }""")),
    )

    @Test fun rulesAreChecked() {
        val text = flatWithExercise("""{ "type": "gaps", "items": [ { "text": "{{a}}" } ] }""").replace("\"name\": \"X\"", """"name": "X",
            "rules": { "grading": { "type": "threshold", "min": 1.5 }, "mastery": { "type": "consecutive", "learning": 0, "review": 0 },
              "scheduler": { "type": "ladder", "days": [1, 0] } }""")
        assertEquals(
            listOf(
                "rules.grading.min: must be more than 0 and at most 1, like 0.75",
                "rules.mastery.learning: must be at least 1",
                "rules.mastery.review: must be at least 1",
                "rules.scheduler.days[1]: must be at least 1 day",
            ),
            problems(text),
        )
        val empty = text.replace("[1, 0]", "[]").replace("1.5", "0.5").replace("\"learning\": 0, \"review\": 0", "\"learning\": 2, \"review\": 1")
        assertEquals(listOf("rules.scheduler.days: needs at least one interval"), problems(empty))
        val unknownPreset = flatWithExercise("""{ "type": "gaps", "items": [ { "text": "{{a}}" } ] }""").replace("\"name\": \"X\"", """"name": "X", "rules": { "preset": "turbo" }""")
        assertTrue(problems(unknownPreset).single().startsWith("rules.preset: "), problems(unknownPreset).single())
    }

    @Test fun aDailyLimitIsAtLeastOne() {
        val course = flatWithExercise("""{ "type": "gaps", "items": [ { "text": "{{a}}" } ] }""")
        fun with(field: String) = course.replace("\"name\": \"X\"", "\"name\": \"X\", $field")
        assertEquals(PickerSpec.Conveyor(newPerDay = 10), read(with("\"rules\": { \"picker\": { \"type\": \"conveyor\", \"newPerDay\": 10 } }")).course.rules?.picker)
        assertEquals(listOf("rules.picker.newPerDay: must be at least 1, or left out for no limit"),
            problems(with("\"rules\": { \"picker\": { \"type\": \"alternate\", \"newPerDay\": 0 } }")))
        assertNull(read(course).course.rules, "no rules, no limit")
    }

    @Test fun anExpandModelAnswerMustPassItsKeys() {
        val course = flatWithExercise("""{ "type": "expand", "items": [ { "text": "{{always borrowing|borrowing it}}", "keys": [["always", "borrowing"]] } ] }""")
        assertEquals(listOf("topics[0].exercises[0].items[0].keys: the model answer \"borrowing it\" doesn't pass them: Not found: always"), problems(course))
    }

    @Test fun theOldWaysOfWritingRulesAreNotRead() {
        val file = flatWithExercise("""{ "type": "gaps", "items": [ { "text": "{{a}}" } ] }""")
        assertTrue(problems(file.replace("\"name\": \"X\"", "\"name\": \"X\", \"settings\": { \"allowTypos\": false }")).single().contains("settings"))
        assertTrue(problems(file.replace("\"name\": \"X\"", "\"name\": \"X\", \"rules\": { \"picker\": { \"type\": \"random\" } }")).single().startsWith("rules.picker"))
    }

    @Test fun linksMustPointAtSomethingThatExists() {
        val text = CourseSamples.units
            .replace("{ \"section\": \"$SECTION_B\" }", "{ \"section\": \"$TOPIC_ID\" }")
            .replace("{ \"unit\": \"$UNIT_ID\" }", "{ \"unit\": \"$COURSE_ID\" }")
        assertEquals(
            listOf(
                "units[0].theory.blocks[1].blocks[0].links[1].unit: this course has no unit with id \"$COURSE_ID\"",
                "units[0].topics[0].explanation.blocks[0].links[0].section: this course has no theory section with id \"$TOPIC_ID\"",
            ),
            problems(text),
        )
        val flatLink = flatWithExercise("""{ "type": "gaps", "items": [ { "text": "{{a}}" } ],
            "explanation": { "format": "blocks", "blocks": [ { "type": "seeAlso", "links": [ { "section": "$SECTION_A" } ] } ] } }""")
        assertEquals(listOf("topics[0].exercises[0].explanation.blocks[0].links[0].section: this course has no theory section with id \"$SECTION_A\""), problems(flatLink))
    }

    @Test fun sectionIdsAreUniqueWithinTheCourse() {
        val text = CourseSamples.units.replace("\"id\": \"$SECTION_B\"", "\"id\": \"$SECTION_A\"")
        assertEquals(
            listOf(
                "units[0].theory.blocks[1].id: another section of this course has the id \"$SECTION_A\"",
                "units[0].topics[0].explanation.blocks[0].links[0].section: this course has no theory section with id \"$SECTION_B\"",
            ),
            problems(text),
        )
    }

    @Test fun aSectionIdMustBeAUuid() {
        val text = CourseSamples.units.replace("\"id\": \"$SECTION_A\"", "\"id\": \"not-finished\"")
        assertTrue(problems(text).single().startsWith("units[0].theory.blocks[0].id"), problems(text).single())
    }

    // writing

    @Test fun writeThenReadGivesTheSameCourse() {
        for (sample in listOf(CourseSamples.units, CourseSamples.flat)) {
            val course = read(sample).course
            val written = CourseJson.write(course)
            assertEquals(course, read(written).course)
            assertEquals(course.copy(minAppVersion = AppVersion(0, 8, 11)), CourseJson.readStored(written, AppVersion(0, 8, 11)))
            assertEquals(written, CourseJson.write(read(written).course))
        }
    }

    @Test fun aWrittenCourseHasNoFormatVersionAndNoStamp() {
        val written = CourseJson.write(read(CourseSamples.flat).course.copy(minAppVersion = AppVersion(0, 8, 11)))
        assertFalse("formatVersion" in written, written)
        assertFalse("minAppVersion" in written, "the stamp is beside the document, not in it")
    }

    @Test fun aFormatVersionLeftInAFileIsIgnored() {
        val file = CourseSamples.flat.replaceFirst("{", "{ \"formatVersion\": 13,")
        assertEquals(read(CourseSamples.flat).course.name, read(file).course.name)
        assertFalse("formatVersion" in CourseJson.write(read(file).course))
    }

    @Test fun storedDocumentsAreReadWithoutChecksAndKeepTheirStamp() {
        val course = read(CourseSamples.flat).course
        val stored = CourseJson.readStored(CourseJson.write(course), AppVersion(0, 8, 11))
        assertEquals(AppVersion(0, 8, 11), stored.minAppVersion)
        assertEquals(course, stored.copy(minAppVersion = null))
        assertFailsWith<CourseFormatException> { CourseJson.readStored("""{ "name": 5 }""", AppVersion(0, 8, 11)) }
        assertEquals(course.name, CourseJson.readStored(CourseJson.write(course).replaceFirst("{", "{ \"formatVersion\": 13,"), AppVersion(0, 8, 11)).name)
    }

    // migrations: a document is as old as the version it was stamped with

    private val renameName = CourseMigration(AppVersion(0, 9, 0)) { root ->
        JsonObject(root - "title" + ("name" to (root["title"] ?: JsonPrimitive("?"))))
    }
    private val upperName = CourseMigration(AppVersion(0, 9, 5)) { root ->
        JsonObject(root + ("name" to JsonPrimitive((root["name"] as JsonPrimitive).content.uppercase())))
    }

    private fun stored(text: String, stamp: AppVersion?, vararg migrations: CourseMigration) =
        CourseJson.readStored(text, stamp, migrations.toList())

    private val oldWriting = """{ "id": "$COURSE_ID", "title": "Spanish", "createdAt": "2026-11-01T10:00:00Z", "updatedAt": "2026-11-01T10:00:00Z", "topics": [] }"""

    @Test fun aMigrationAppliesToADocumentStampedBeforeItsVersion() {
        assertEquals("Spanish", stored(oldWriting, AppVersion(0, 8, 11), renameName).name)
        assertEquals("Spanish", stored(oldWriting, AppVersion.ZERO, renameName).name)
    }

    @Test fun aMigrationSkipsADocumentStampedAtOrAfterItsVersion() {
        val written = oldWriting.replace("\"title\"", "\"name\"")
        assertEquals("Spanish", stored(written, AppVersion(0, 9, 0), renameName).name, "stamped with the version itself: already written that way")
        assertEquals("Spanish", stored(written, AppVersion(0, 9, 3), renameName).name)
    }

    @Test fun migrationsRunOldestFirstAndOnlyTheOnesAfterTheStamp() {
        assertEquals("SPANISH", stored(oldWriting, AppVersion(0, 8, 0), upperName, renameName).name, "the rename first, then the upper case, whatever the list order")
        assertEquals("SPANISH", stored(oldWriting.replace("\"title\"", "\"name\""), AppVersion(0, 9, 0), renameName, upperName).name, "only the second applies")
        assertEquals("Spanish", stored(oldWriting.replace("\"title\"", "\"name\""), AppVersion(0, 9, 5), renameName, upperName).name)
    }

    @Test fun withoutAStampNothingIsMigrated() = assertEquals("Spanish", stored(oldWriting.replace("\"title\"", "\"name\""), null, renameName).name)
}
