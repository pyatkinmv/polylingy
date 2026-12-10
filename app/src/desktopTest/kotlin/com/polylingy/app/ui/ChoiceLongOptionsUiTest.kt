package com.polylingy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.polylingy.content.ContentJson
import com.polylingy.content.Exercise
import com.polylingy.content.compose.ContentTheme
import com.polylingy.content.compose.ExerciseView
import com.polylingy.content.compose.Palettes
import com.polylingy.content.emptyResponse
import kotlin.test.Test

/** Options longer together than the line wrap onto the next line at their own width, never squeezed into a column of letters. */
class ChoiceLongOptionsUiTest {
    private val choice = ContentJson.decode(Exercise.serializer(), """
        { "id": "7a1c2b8e-3d4a-4f5b-9c6d-7e8f9a0b1c2d", "type": "choice",
          "items": [
            { "text": "Что несёт в руках герой картины? {{красное знамя|хлеб и соль|серп и молот|винтовку и штык}}" },
            { "text": "Что случилось с художником в 1930 году? {{его арестовали|его наградили|он уехал во Францию|он ослеп}}" },
            { "text": "Где хранится картина? {{в Третьяковке|в Музее Пушкина|в Русском музее}}" }
          ] }
    """)

    @Test fun longOptionsWrapAtTheirOwnWidth() = runDesktopComposeUiTest(width = 400, height = 520) {
        setContent {
            MaterialTheme {
                var response by remember { mutableStateOf(choice.emptyResponse()) }
                Column(Modifier.fillMaxSize().background(Color(0xFFFAF7F0)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ContentTheme(Palettes.all.first().colors) {
                        ExerciseView(choice, response, null, { response = it }, onSubmit = {}, seed = 3, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        // A pill squeezed to a column of letters would be several lines tall; at its own width it is one line.
        check(onNodeWithText("красное знамя").getUnclippedBoundsInRoot().let { it.bottom - it.top } <= 48.dp) { "красное знамя is squeezed" }
        check(onNodeWithText("его арестовали").getUnclippedBoundsInRoot().let { it.bottom - it.top } <= 48.dp) { "его арестовали is squeezed" }
        screenshot("choice-long-options")
    }
}
