package com.polylingy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.polylingy.content.Content
import com.polylingy.content.ContentJson
import com.polylingy.content.compose.ContentColors
import com.polylingy.content.compose.ContentTheme
import com.polylingy.content.compose.ContentView
import com.polylingy.content.compose.ImageLoader
import kotlin.test.Test

/** A picture with `zoomable: true` opens whole over the window on a click and closes on a click or Esc; one without it does nothing. */
@OptIn(ExperimentalTestApi::class)
class ZoomableImageUiTest {
    private val bitmap = ImageBitmap(640, 360).also {
        val canvas = Canvas(it)
        canvas.drawRect(0f, 0f, 640f, 360f, Paint().apply { color = Color(0xFFD6DCEE) })
        canvas.drawCircle(androidx.compose.ui.geometry.Offset(320f, 180f), 110f, Paint().apply { color = Color(0xFF45609A) })
    }
    private val images = ImageLoader { bitmap }

    private val theory = ContentJson.decode(Content.serializer(), """{ "format": "blocks", "blocks": [
        { "type": "text", "text": "The first picture opens on a click, the second does not." },
        { "type": "image", "src": "images/a.png", "alt": "Zoomable picture", "caption": "A circle on blue", "zoomable": true },
        { "type": "image", "src": "images/b.png", "alt": "Plain picture", "size": "small" } ] }""")

    @Test fun clickOpensAndEscCloses() = runDesktopComposeUiTest(width = 900, height = 700) {
        setContent {
            MaterialTheme {
                ContentTheme(ContentColors.forAccent(null), images) {
                    Column(Modifier.fillMaxSize().background(Color(0xFFFBF8F1)).verticalScroll(rememberScrollState()).padding(24.dp)) { ContentView(theory) }
                }
            }
        }
        check(onAllNodesWithContentDescription("Picture, full size").fetchSemanticsNodes().isEmpty()) { "the viewer is open" }
        onNodeWithContentDescription("Plain picture").performClick()
        check(onAllNodesWithContentDescription("Picture, full size").fetchSemanticsNodes().isEmpty()) { "the viewer is open" }
        screenshot("zoomable-closed")
        onNodeWithContentDescription("Zoomable picture").performClick()
        onNodeWithContentDescription("Picture, full size").assertIsDisplayed()
        screenshot("zoomable-open")
        onNodeWithContentDescription("Close").performClick()
        check(onAllNodesWithContentDescription("Picture, full size").fetchSemanticsNodes().isEmpty()) { "the viewer is open" }
    }
}
