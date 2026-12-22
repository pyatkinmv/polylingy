package com.polylingy.app.study

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polylingy.app.Navigator
import com.polylingy.app.course.AdminButton
import com.polylingy.app.course.TheoryButton
import com.polylingy.app.ui.Look
import com.polylingy.app.ui.LocalCompact
import com.polylingy.app.ui.Page
import com.polylingy.app.ui.ScrollPage
import com.polylingy.app.ui.onEnter
import com.polylingy.app.ui.PracticeButton
import com.polylingy.app.ui.TopBar
import com.polylingy.app.ui.dayPhrase
import com.polylingy.content.Block
import com.polylingy.content.Exercise
import com.polylingy.content.isComplete
import com.polylingy.content.compose.ContentColors
import com.polylingy.content.compose.ContentTheme
import com.polylingy.content.compose.ExerciseView
import com.polylingy.content.compose.ExplanationView
import com.polylingy.content.compose.ImageLoader
import com.polylingy.core.content.Course
import com.polylingy.core.study.PracticeScope
import kotlinx.datetime.LocalDate

@Composable
fun StudyScreen(viewModel: StudyViewModel, images: ImageLoader, today: LocalDate, go: Navigator) {
    val state by viewModel.state.collectAsState()
    val course = viewModel.course
    val links = remember(course) { course?.let(::CourseLinks) }

    Column(Modifier.fillMaxSize()) {
        val exercise = state as? StudyState.Exercise
        val unit = exercise?.next?.unit ?: course?.units?.firstOrNull { it.id == viewModel.unitId }
        val unitIndex = course?.units?.indexOfFirst { it.id == unit?.id } ?: -1
        val crumbs = buildList {
            add("Courses" to go::courses)
            if (course != null) add(course.name to { go.backToCourse(course.id) })
            if (course != null && unit != null) add(unit.title to { go.backToUnit(course.id, unit.id) })
            exercise?.let { add(it.next.topic.title to null) }
        }
        TopBar(crumbs) {
            if (exercise?.review == true) Text(
                "Review",
                Modifier.background(Look.WarnBg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 2.dp),
                color = Look.Warn,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (course != null && unit?.theory != null) TheoryButton(Look.Green) { go.theory(course.id, unit.id, back = true) }
            // The page of the topic being studied: its theory and every exercise, checked without recording anything.
            if (course != null && unit != null && exercise != null) AdminButton(Look.Green) { go.admin(course.id, unit.id, exercise.next.topic.id) }
        }
        when (val s = state) {
            is StudyState.Exercise -> ExerciseBody(s, course!!, links!!, images, today, viewModel::change, viewModel::check, viewModel::next, go)
            is StudyState.Done -> DoneBody(s, viewModel.unitId != null, today, go) { viewModel.unitId?.let { id -> go.practice(viewModel.courseId, PracticeScope.Unit(id)) } ?: go.practice(viewModel.courseId, PracticeScope.Course) }
            StudyState.Missing -> Page {
                Text("Nothing to show here.", color = Look.Muted)
                Button(onClick = go::back) { Text("Back") }
            }
        }
    }
}

/** One exercise with its check and its explanations; shared by studying and by extra practice. */
@Composable
internal fun ExerciseBody(
    state: StudyState.Exercise,
    course: Course,
    links: CourseLinks,
    images: ImageLoader,
    today: LocalDate,
    onChange: (com.polylingy.content.Response) -> Unit,
    onCheck: () -> Unit,
    onNext: () -> Unit,
    go: Navigator,
) {
    val accent = Look.Green
    val complete = state.next.exercise.isComplete(state.response)
    // Enter checks the answer, and once it is checked, goes on: the whole exercise answers the key, not only a blank.
    val enter = Modifier.onEnter(takeFocus = Triple(state.next.exercise.id, state.seed, state.outcome != null)) {
        when {
            state.outcome != null -> { onNext(); true }
            complete -> { onCheck(); true }
            else -> false
        }
    }
    val compact = LocalCompact.current
    val page: @Composable () -> Unit = { ScrollPage(enter) {
        state.outcome?.let { outcome ->
            val checks = outcome.checks
            val (fg, bg) = when {
                checks.any { it.result == com.polylingy.content.ItemResult.WRONG } -> Look.Wrong to Look.WrongBg
                checks.any { it.result == com.polylingy.content.ItemResult.TYPO } -> Look.Warn to Look.WarnBg
                else -> Look.Green to Color(0xFFE4F0E7)
            }
            Column(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text(checkLine(checks), color = fg, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                progressLine(outcome) { dayPhrase(it, today) }?.let { Text(it, color = fg) }
            }
        }
        val onLink: (Block.Link) -> Unit = { link -> links.target(link)?.let { go.theory(course.id, it.unitId, it.section, back = true) } }
        ContentTheme(null, images, links.names, extraKeys = course.extraKeys) {
            ExerciseView(
                exercise = state.next.exercise,
                response = state.response,
                checks = state.checks,
                onChange = onChange,
                onSubmit = onCheck,
                onLink = onLink,
                seed = state.seed,
            )
            // The topic's explanation follows the exercise's own one, headed by the topic's title (content-format.md, explanations).
            val topicExplanation = state.next.topic.explanation
            if (state.outcome != null && topicExplanation != null) {
                ExplanationView(topicExplanation, onLink, title = state.next.topic.title)
            }
        }
        if (compact) androidx.compose.foundation.layout.Spacer(Modifier.height(80.dp))
        if (!compact) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val colors = Look.buttonColors(accent)
            if (state.outcome == null) {
                Button(onClick = onCheck, enabled = complete, colors = colors, shape = RoundedCornerShape(8.dp)) { Text("Check") }
                if (!complete) Text("Answer every item to check", color = Look.Faint, fontSize = 13.sp)
                else Text(if (state.next.exercise.hasBlanks()) "Tab — next blank · Enter — check" else "Enter — check", color = Look.Faint, fontSize = 13.sp)
            } else {
                Button(onClick = onNext, colors = colors, shape = RoundedCornerShape(8.dp)) { Text("Next →") }
                Text("Enter — next", color = Look.Faint, fontSize = 13.sp)
            }
        }
    } }
    if (!compact) return page()
    // A phone: the control floats at the bottom right, so it never has to be scrolled to and there is no empty strip. "Check" is an
    // oval with the word; once checked it becomes a round arrow. It shows only when there is something to do. The page keeps room under it.
    Box(Modifier.fillMaxSize()) {
        page()
        // The button is chosen by a mode and animated by AnimatedContent, which keeps drawing the OLD mode while it leaves: with a plain
        // AnimatedVisibility the leaving arrow turned into "Check" for a moment, because the next exercise has no outcome yet.
        val mode = when {
            state.outcome != null -> 2
            complete -> 1
            else -> 0
        }
        androidx.compose.animation.AnimatedContent(
            targetState = mode,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            transitionSpec = {
                (androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn()) togetherWith
                    (androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut())
            },
        ) { shown ->
            val colors = Look.buttonColors(accent)
            val lift = ButtonDefaults.buttonElevation(defaultElevation = 6.dp, pressedElevation = 2.dp)
            when (shown) {
                1 -> Button(
                    onClick = onCheck, colors = colors, elevation = lift, shape = CircleShape,
                    modifier = Modifier.height(52.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 26.dp),
                ) { Text("Check", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                2 -> Button(
                    onClick = onNext, colors = colors, elevation = lift, shape = CircleShape,
                    modifier = Modifier.size(56.dp).semantics { contentDescription = "Next" },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                ) { Text("→", fontSize = 26.sp, fontWeight = FontWeight.Bold) }
                else -> Box(Modifier.size(1.dp))
            }
        }
    }
}

private fun Exercise.hasBlanks() = this is Exercise.Gaps || this is Exercise.Pictures || this is Exercise.Table

@Composable
private fun DoneBody(state: StudyState.Done, inUnit: Boolean, today: LocalDate, go: Navigator, onPractise: () -> Unit) {
    val counts = state.counts
    Box(Modifier.fillMaxWidth().padding(top = 72.dp), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(72.dp).background(Color(0xFFE4F0E7), CircleShape), contentAlignment = Alignment.Center) {
                Text("✓", color = Look.Green, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            }
            Text("That’s all for today", style = MaterialTheme.typography.headlineMedium)
            val where = if (inUnit) "in this unit" else "in this course"
            Text(
                counts.nextReview?.let { "Nothing is due $where. The next review is ${dayPhrase(it, today)}." }
                    ?: "Everything $where is learned for good.",
                color = Look.Muted,
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                "${counts.learned} of ${counts.total} learned · ${counts.learnedForGood} for good",
                Modifier.background(Look.Card, RoundedCornerShape(10.dp)).border(1.dp, Look.Line, RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                color = Look.Muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = go::back, shape = RoundedCornerShape(8.dp)) { Text(if (inUnit) "Back to the unit" else "Back to the course") }
                if (state.canPractise) PracticeButton(onPractise)
            }
            if (state.canPractise) Text("Extra practice goes over what you have already seen and doesn’t change your plan.", color = Look.Faint, fontSize = 13.sp)
        }
    }
}
