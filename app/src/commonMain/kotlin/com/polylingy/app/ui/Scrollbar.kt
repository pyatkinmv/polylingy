package com.polylingy.app.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What a scrollbar needs to know about a scrolling list, whatever the list is made of: where it stands (0..1), how much of
 * it the window shows (0..1, 1 means there is nothing to scroll) and how to move it when the bar is dragged.
 */
class ScrollMetrics(
    val position: () -> Float,
    val shown: (viewportPx: Float) -> Float,
    val moveTo: suspend (Float) -> Unit,
) {
    companion object {
        /** A column that scrolls as a whole: exact. */
        fun of(state: ScrollState) = ScrollMetrics(
            position = { if (state.maxValue in 1 until Int.MAX_VALUE) state.value.toFloat() / state.maxValue else 0f },
            shown = { viewport -> if (state.maxValue in 1 until Int.MAX_VALUE) viewport / (viewport + state.maxValue) else 1f },
            moveTo = { state.scrollTo((it * state.maxValue).toInt()) },
        )

        /** A lazy list: only the items on screen are known, so the bar goes by item number (a good guess, not exact). */
        fun of(state: LazyListState) = ScrollMetrics(
            position = {
                val info = state.layoutInfo
                val total = info.totalItemsCount
                val visible = info.visibleItemsInfo.size
                val first = info.visibleItemsInfo.firstOrNull()
                if (total <= visible || first == null) 0f
                else ((state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset.toFloat() / first.size.coerceAtLeast(1)) / (total - visible)).coerceIn(0f, 1f)
            },
            shown = {
                val info = state.layoutInfo
                if (info.totalItemsCount == 0) 1f else (info.visibleItemsInfo.size.toFloat() / info.totalItemsCount).coerceIn(0f, 1f)
            },
            moveTo = { state.scrollToItem((it * (state.layoutInfo.totalItemsCount - 1)).toInt().coerceAtLeast(0)) },
        )
    }
}

/**
 * A thin bar at the right edge of the window, in the app's own quiet look: it shows while the page moves and when the mouse is
 * near it, then fades out. It can be dragged. Put it in a [Box] over the scrolling content (the same height).
 */
@Composable
fun ThinScrollbar(metrics: ScrollMetrics, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    val position = metrics.position()
    LaunchedEffect(position) {
        moving = true
        delay(900)
        moving = false
    }
    val alpha by animateFloatAsState(if (hovered || dragging || moving) 1f else 0f, tween(250))
    val width by animateDpAsState(if (hovered || dragging) 8.dp else 4.dp, tween(120))
    BoxWithConstraints(modifier.fillMaxHeight().width(18.dp).hoverable(source)) {
        val viewport = with(LocalDensity.current) { maxHeight.toPx() }
        val shown = metrics.shown(viewport)
        if (shown < 1f && viewport > 0f) {
            val density = LocalDensity.current
            val thumbPx = (viewport * shown).coerceAtLeast(with(density) { 36.dp.toPx() }).coerceAtMost(viewport)
            val travel = (viewport - thumbPx).coerceAtLeast(1f)
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(-with(density) { 4.dp.roundToPx() }, (position * travel).toInt()) }
                    .width(width)
                    .height(with(density) { thumbPx.toDp() })
                    .background(if (hovered || dragging) Look.Faint.copy(alpha = alpha * 0.85f) else Look.Rule.copy(alpha = alpha), RoundedCornerShape(50))
                    .semantics { contentDescription = "Scrollbar" }
                    .pointerInput(metrics) {
                        var at = 0f
                        detectDragGestures(
                            onDragStart = { dragging = true; at = metrics.position() },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, drag ->
                            change.consume()
                            at = (at + drag.y / travel).coerceIn(0f, 1f)
                            scope.launch { metrics.moveTo(at) }
                        }
                    },
            )
        }
    }
}

/**
 * A page that scrolls: [Page] inside a scroll, the whole window (not only the column in the middle) answers the mouse wheel,
 * and a [ThinScrollbar] sits at the window's edge.
 */
@Composable
fun ScrollPage(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val reverse = ScrollableDefaults.reverseDirection(LocalLayoutDirection.current, Orientation.Vertical, reverseScrolling = false)
    Box(Modifier.fillMaxSize().scrollable(scroll, Orientation.Vertical, reverseDirection = reverse)) {
        Page(modifier.verticalScroll(scroll), content)
        ThinScrollbar(ScrollMetrics.of(scroll), Modifier.align(Alignment.CenterEnd))
    }
}

/** The same bar over a screen that has its own scroll state (the statistics screen). */
@Composable
fun ScrollBox(state: ScrollState, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize()) {
        content()
        ThinScrollbar(ScrollMetrics.of(state), Modifier.align(Alignment.CenterEnd))
    }
}

