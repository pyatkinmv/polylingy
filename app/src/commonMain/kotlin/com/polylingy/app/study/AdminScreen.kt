package com.polylingy.app.study

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polylingy.app.Navigator
import com.polylingy.app.ui.Kicker
import com.polylingy.app.ui.Look
import com.polylingy.app.ui.PageItem
import com.polylingy.app.ui.ScrollMetrics
import com.polylingy.app.ui.ThinScrollbar
import com.polylingy.app.ui.TopBar
import com.polylingy.app.ui.onEnter
import com.polylingy.content.Block
import com.polylingy.content.Exercise
import com.polylingy.content.ItemCheck
import com.polylingy.content.Response
import com.polylingy.content.compose.ContentTheme
import com.polylingy.content.compose.ContentView
import com.polylingy.content.compose.ExerciseView
import com.polylingy.content.compose.ExplanationView
import com.polylingy.content.compose.ImageLoader
import com.polylingy.content.compose.InlineText
import com.polylingy.content.emptyResponse
import com.polylingy.content.isComplete
import com.polylingy.content.solvedResponse
import com.polylingy.core.content.Course
import com.polylingy.core.content.CourseUnit
import com.polylingy.core.content.Topic
import com.polylingy.core.study.StudyService
import kotlin.uuid.Uuid

/**
 * A unit as the author sees it: the whole theory, then every exercise of every topic one under another, all in one column.
 * With [topicId] only that topic: its theory (the explanation that follows each exercise in the lessons, shown once) and its exercises.
 * For reviewing a course, not for learning: exercises can be answered and checked here, but nothing is written to the
 * journal and no progress changes. [study] is used only to check an answer without recording it.
 *
 * The page is a lazy list: a whole unit is far higher than one element may be, and only what is on screen is built.
 *
 * "Show answers" fills every exercise with its key and shows it checked. The shuffled order of options is fixed by the
 * exercise id, so the page looks the same each time it is opened.
 */
@Composable
fun AdminScreen(
    course: Course,
    unitId: Uuid?,
    topicId: Uuid?,
    study: StudyService,
    images: ImageLoader,
    go: Navigator,
    /** What the page is called in its crumbs and kicker; a draft of a topic made by the AI is not an "Admin" page. */
    label: String = "Admin",
    /** Replaces the crumbs of the top bar (a draft belongs to no course page the usual crumbs lead to). */
    crumbs: List<Pair<String, (() -> Unit)?>>? = null,
    /** What goes between the page's heading and its first block, such as the controls of a draft. */
    header: (@Composable () -> Unit)? = null,
    /** The line under the heading; the usual one says what an admin page does. */
    description: String? = null,
) {
    // One unit (or one topic of it), or with no unit the whole course: every unit one under another, or the topics of a course without units.
    val index = unitId?.let { id -> course.units.indexOfFirst { it.id == id } } ?: -1
    val unit = course.units.getOrNull(index)
    if (unitId != null && unit == null) return
    val single = if (unit == null) null else topicId?.let { id -> unit.topics.firstOrNull { it.id == id } }
    val sections = when {
        unit != null -> listOf(AdminSection(index, unit, if (topicId == null) unit.topics else listOfNotNull(single)))
        course.units.isNotEmpty() -> course.units.mapIndexed { i, u -> AdminSection(i, u, u.topics) }
        else -> listOf(AdminSection(null, null, course.topics))
    }
    val links = remember(course) { CourseLinks(course) }
    var showKey by remember { mutableStateOf(false) }
    var highlight by remember { mutableStateOf<Uuid?>(null) }
    // What was entered and checked, per exercise; kept only while the page is open.
    val responses = remember(unitId, topicId) { mutableStateMapOf<Uuid, Response>() }
    val checked = remember(unitId, topicId) { mutableStateMapOf<Uuid, List<ItemCheck>>() }
    val onLink: (Block.Link) -> Unit = { link ->
        links.target(link)?.let { target ->
            if (unitId == null || target.unitId == unitId) highlight = target.section.also { if (it == highlight) highlight = null }
            else go.theory(course.id, target.unitId, target.section, back = true)
        }
    }

    fun androidx.compose.foundation.lazy.LazyListScope.unitItems(sec: AdminSection) {
        if (unit == null && sec.unit != null) item {
            PageItem {
                HorizontalDivider(color = Look.Line)
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(sec.unit.title, style = MaterialTheme.typography.headlineSmall)
                    sec.unit.subtitle?.let { InlineText(it, style = MaterialTheme.typography.bodyLarge.copy(color = Look.Muted)) }
                }
            }
        }
        if (single == null) sec.unit?.theory?.let { theory ->
            item { PageItem { ContentView(theory, Modifier.padding(top = 8.dp), onLink = onLink, highlight = highlight) } }
        }
        sec.topics.forEach { topic ->
            item {
                PageItem {
                    if (single == null) {
                        HorizontalDivider(color = Look.Line)
                        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Kicker("Topic ${sec.topics.indexOf(topic) + 1} · ${topic.exercises.size} ${if (topic.exercises.size == 1) "exercise" else "exercises"}")
                            Text(topic.title, style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    // On the page of one topic its theory is shown once, here; on a whole unit it follows every checked exercise.
                    if (single != null) topic.explanation?.let { ExplanationView(it, onLink, title = topic.title) }
                }
            }
            itemsIndexed(topic.exercises, key = { _, exercise -> exercise.id.toString() }) { e, exercise ->
                PageItem {
                    if (exercise is Exercise.Unknown) {
                        Text("Exercise ${e + 1}: needs a newer version of Polylingy.", color = Look.Muted)
                        return@PageItem
                    }
                    val key = remember(exercise.id) { exercise.solvedResponse() }
                    val response = if (showKey) key else responses[exercise.id] ?: exercise.emptyResponse()
                    val checks = if (showKey) study.preview(course.id, exercise, key) else checked[exercise.id]
                    val complete = exercise.isComplete(response)
                    Column(
                        Modifier.fillMaxWidth().background(Look.Card, RoundedCornerShape(12.dp)).border(1.dp, Look.Line, RoundedCornerShape(12.dp)).padding(20.dp)
                            // Enter checks the exercise the keyboard is in; there are many on the page, so it needs a click inside the card first.
                            .onEnter {
                                if (!showKey && checked[exercise.id] == null && complete) {
                                    checked[exercise.id] = study.preview(course.id, exercise, response)
                                    true
                                } else false
                            },
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Exercise ${e + 1} · ${exercise::class.simpleName?.lowercase()}", fontSize = 12.sp, color = Look.Faint)
                        ExerciseView(
                            exercise = exercise,
                            response = response,
                            checks = checks,
                            onChange = { if (!showKey && checked[exercise.id] == null) responses[exercise.id] = it },
                            onSubmit = {
                                if (!showKey && complete) checked[exercise.id] = study.preview(course.id, exercise, response)
                            },
                            onLink = onLink,
                            seed = exercise.id.hashCode(),
                        )
                        // The topic's explanation follows the exercise's own one, as in the lessons (a single topic shows it once, above).
                        val explanation = topic.explanation
                        if (single == null && checks != null && explanation != null) ExplanationView(explanation, onLink, title = topic.title)
                        if (!showKey) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (checked[exercise.id] == null) {
                                Button(
                                    onClick = { checked[exercise.id] = study.preview(course.id, exercise, response) },
                                    enabled = complete,
                                    colors = Look.buttonColors(),
                                    shape = RoundedCornerShape(8.dp),
                                ) { Text("Check") }
                            } else {
                                OutlinedButton(onClick = { checked.remove(exercise.id); responses.remove(exercise.id) }, shape = RoundedCornerShape(8.dp)) { Text("Again") }
                            }
                        }
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            crumbs ?: buildList {
                add("My Courses" to go::courses)
                if (unit != null) add(course.name to { go.backToCourse(course.id) }) else add(course.name to { go.back() })
                if (unit != null) add(unit.title to { go.backToUnit(course.id, unit.id) })
                if (single != null) add(single.title to { go.back() })
                add(label to null)
            },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Show answers", fontSize = 14.sp, color = Look.Muted)
                Switch(checked = showKey, onCheckedChange = { showKey = it })
            }
        }
        val list = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            ContentTheme(null, images, links.names, extraKeys = course.extraKeys) {
                LazyColumn(Modifier.fillMaxSize(), state = list) {
                    item {
                        Spacer(Modifier.height(28.dp))
                        PageItem {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (unit == null) {
                                    Kicker("Admin · Course")
                                    Text(course.name, style = MaterialTheme.typography.headlineMedium)
                                    course.description?.let { InlineText(it, style = MaterialTheme.typography.bodyLarge.copy(color = Look.Muted)) }
                                    Text("The whole course on one page: the theory and every exercise of every unit. Answers are checked but not recorded: no progress changes.", color = Look.Faint, fontSize = 13.sp)
                                } else {
                                    Kicker(if (single != null) "$label · Topic ${unit.topics.indexOf(single) + 1} · ${single.exercises.size} ${if (single.exercises.size == 1) "exercise" else "exercises"}" else label)
                                    Text(single?.title ?: unit.title, style = MaterialTheme.typography.headlineMedium)
                                    if (single == null) unit.subtitle?.let { InlineText(it, style = MaterialTheme.typography.bodyLarge.copy(color = Look.Muted)) }
                                    Text(
                                        description ?: if (single != null) "The theory and every exercise of the topic on one page. Answers are checked but not recorded: no progress changes."
                                        else "Everything of the unit on one page. Answers are checked but not recorded: no progress changes.",
                                        color = Look.Faint,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }
                    }
                    header?.let { h -> item { PageItem { h() } } }
                    sections.forEach { sec -> unitItems(sec) }
                    item { Spacer(Modifier.height(28.dp)) }
                }
            }
            ThinScrollbar(ScrollMetrics.of(list), Modifier.align(Alignment.CenterEnd))
        }
    }
}

/** What of a course one admin page shows from one place: a unit with the topics shown (its [number] counts from 0), or the topics of a course without units. */
private class AdminSection(val number: Int?, val unit: CourseUnit?, val topics: List<Topic>)
