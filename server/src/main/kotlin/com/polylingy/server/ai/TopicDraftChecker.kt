package com.polylingy.server.ai

import com.polylingy.core.content.CourseFormatException
import com.polylingy.core.content.CourseJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

/** What came of reading an answer of the model: a [topic] to show (with [warnings]) or [problems] to tell the model about. */
class CheckedTopic(val topic: JsonObject?, val problems: List<String>, val warnings: List<String>)

/**
 * The model's answer is never passed on as it came: it is read as a topic of a course file with every check of the import (`CourseJson`),
 * and then with the checks of what the model is known to get wrong and the import cannot see (an option written outside its braces still
 * parses as one blank). Rules that belong to one preset (how many exercises of which kind) are not here: they are the preset's own business.
 */
object TopicDraftChecker {
    const val MIN_EXERCISES = 3
    const val USUAL_EXERCISES = 6

    private val json = Json { ignoreUnknownKeys = false }

    /** `{{answer}}|more` : the alternatives of a blank stand inside its braces. */
    private val outsideBraces = Regex("""\}\}[^\s\[]*\|""")

    fun check(answer: String, now: Instant): CheckedTopic {
        val topic = try {
            json.parseToJsonElement(answer) as? JsonObject ?: return failed("the answer is not a JSON object")
        } catch (e: Exception) {
            return failed("the answer is not valid JSON")
        }
        val problems = mutableListOf<String>()
        val exercises = (topic["exercises"] as? JsonArray).orEmpty()
        if (exercises.size < MIN_EXERCISES) problems += "exercises: there must be at least $MIN_EXERCISES, found ${exercises.size}"
        try {
            CourseJson.read(wrap(topic).toString(), now)
        } catch (e: CourseFormatException) {
            problems += e.problems.map { it.toString().replace("units[0].topics[0]", "topic") }
        }
        exercises.forEachIndexed { i, exercise -> (exercise as? JsonObject)?.let { problems += markupProblems(i, it) } }
        val warnings = if (exercises.size in MIN_EXERCISES until USUAL_EXERCISES) listOf("only ${exercises.size} exercises") else emptyList()
        return if (problems.isEmpty()) CheckedTopic(topic, emptyList(), warnings) else CheckedTopic(null, problems, warnings)
    }

    private fun failed(problem: String) = CheckedTopic(null, listOf(problem), emptyList())

    private fun wrap(topic: JsonObject): JsonObject = buildJsonObject {
        put("name", "Draft")
        put("units", buildJsonArray { add(buildJsonObject { put("title", "Draft"); put("topics", buildJsonArray { add(topic) }) }) })
    }

    private fun markupProblems(index: Int, exercise: JsonObject): List<String> {
        val where = "topic.exercises[$index]"
        val problems = mutableListOf<String>()
        val items = (exercise["items"] as? JsonArray).orEmpty()
        items.forEachIndexed { n, item ->
            val obj = item as? JsonObject ?: return@forEachIndexed
            val text = (obj["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@forEachIndexed
            if (outsideBraces.containsMatchIn(text)) problems += "$where.items[$n].text: alternatives (|) must be written inside the braces: {{a|b}}"
            if (obj["options"] != null && '|' in text) problems += "$where.items[$n].text: a choice with options has no | in its text; the options go in the options list"
        }
        return problems
    }

    private fun JsonElement?.orEmpty(): JsonArray = this as? JsonArray ?: JsonArray(emptyList())
}
