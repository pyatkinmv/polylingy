package com.polylingy.app.ui

import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test

/**
 * Screenshots of a course's topics for before/after comparisons. Not part of the regular suite: runs only with
 * FILM_SHOTS=<spec.json>: {"zip", "course", "unit", "shots": [{"name", "kind": "card", "topic", "height"?} | {"name", "kind": "admin", "height"?}]}.
 * A "card" shot is the screen a topic opens on (its explanation, before "Start exercises"). An "admin" shot is the whole Admin page of the unit
 * with the answers shown, so every exercise stands solved with its explanation; <name>.json lists the top of every exercise and the page height (px).
 */
class FilmShotsUiTest {
    private val spec = System.getenv("FILM_SHOTS")?.let { Json.parseToJsonElement(File(it).readText()).jsonObject }

    @Test fun shots() {
        val spec = spec ?: return
        val zip = File(spec["zip"]!!.jsonPrimitive.content).readBytes()
        val course = spec["course"]!!.jsonPrimitive.content
        val unit = spec["unit"]!!.jsonPrimitive.content
        for (entry in spec["shots"]!!.jsonArray) {
            val e = entry.jsonObject
            val name = e["name"]!!.jsonPrimitive.content
            val kind = e["kind"]!!.jsonPrimitive.content
            val height = e["height"]?.jsonPrimitive?.content?.toInt() ?: if (kind == "card") 2600 else 15000
            appTest({ it.library.import("film.zip", zip) }, width = 832, height = height) {
                click(course)
                test.onNodeWithText(unit).performScrollTo().performClick()
                test.waitForIdle()
                if (kind == "card") {
                    test.onNodeWithText(e["topic"]!!.jsonPrimitive.content).performScrollTo().performClick()
                    test.waitForIdle()
                    screenshot(name)
                } else {
                    click("Admin")
                    test.onNode(isToggleable()).performClick()
                    test.waitForIdle()
                    val tops = test.onAllNodesWithText("Exercise ", substring = true).fetchSemanticsNodes().map { it.boundsInRoot.top }
                    val kickers = test.onAllNodesWithText("Topic ", substring = true).fetchSemanticsNodes().map { it.boundsInRoot.top }
                    val titles = (e["titles"]?.jsonArray ?: kotlinx.serialization.json.JsonArray(emptyList())).joinToString(",") { t ->
                        val title = t.jsonPrimitive.content
                        "\"" + title + "\": " + test.onAllNodesWithText(title).fetchSemanticsNodes().map { it.boundsInRoot.top }
                    }
                    screenshot(name)
                    File(System.getProperty("polylingy.screenshots") ?: ".", "$name.json").writeText("""{"exercises": $tops, "topics": $kickers, "height": $height, "titles": {$titles}}""")
                }
            }
        }
    }
}
