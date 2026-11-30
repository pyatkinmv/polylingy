package com.polylingy.app.ui

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Makes Enter work on a whole exercise, not only inside a blank: [action] is called on Enter anywhere in this part of the
 * screen and says whether it used the key (then the key is not passed on). Holding Enter does not repeat it, so one press
 * cannot check an answer and move on at once. With [takeFocus] the part asks for the keyboard focus when it appears and again
 * whenever [takeFocus] changes (a new exercise), so Enter works without clicking first.
 */
@Composable
fun Modifier.onEnter(takeFocus: Any? = null, action: () -> Boolean): Modifier {
    val focus = remember { FocusRequester() }
    var last = remember { TimeSource.Monotonic.markNow() - 1000.milliseconds }
    if (takeFocus != null) LaunchedEffect(takeFocus) { runCatching { focus.requestFocus() } }
    return this
        .focusRequester(focus)
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || (event.key != Key.Enter && event.key != Key.NumPadEnter)) return@onPreviewKeyEvent false
            if (last.elapsedNow() < 300.milliseconds) return@onPreviewKeyEvent true
            val used = action()
            if (used) last = TimeSource.Monotonic.markNow()
            used
        }
        .focusable()
}
