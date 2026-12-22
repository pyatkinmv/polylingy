package com.polylingy.app.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polylingy.app.Navigator
import com.polylingy.app.study.AdminScreen
import com.polylingy.app.ui.Look
import com.polylingy.client.AiLimits
import com.polylingy.client.AiProblem
import com.polylingy.content.compose.ImageLoader
import com.polylingy.core.content.Course
import com.polylingy.core.content.CourseUnit
import com.polylingy.core.study.StudyService
import kotlinx.coroutines.delay
import kotlin.uuid.Uuid

/**
 * How a selection of text gets the item "Make a topic" in its right-click menu: each platform draws its own menu. [Provide] wraps [content];
 * [onMake] is told the selected text, and null means the item is not offered (no server, offline).
 */
interface SelectionMenu {
    @Composable
    fun Provide(onMake: ((String) -> Unit)?, content: @Composable () -> Unit)
}

/** No extra item: the menu is the platform's own. */
object NoSelectionMenu : SelectionMenu {
    @Composable
    override fun Provide(onMake: ((String) -> Unit)?, content: @Composable () -> Unit) = content()
}

/** What the person is told while the request is out: only what is true (the time passing), never a made-up stage. */
internal fun waitingLine(seconds: Int): String = when {
    seconds < 2 -> "Sending your text…"
    seconds < 15 -> "The AI is writing the topic and its exercises. This usually takes 5–10 seconds."
    seconds < 40 -> "Still working — taking longer than usual."
    else -> "Still waiting. You can cancel and try again."
}

/** The form, the loading of presets and the waiting, over whatever screen the person is on; the draft has a page of its own. */
@Composable
fun TopicMakerDialog(maker: TopicMaker, go: Navigator) {
    val s by maker.state.collectAsState()
    val drafts by maker.drafts.collectAsState()
    var seen by remember { mutableIntStateOf(drafts) }
    // The first draft opens its page; the dialog goes away because the phase is the draft's.
    LaunchedEffect(drafts) { if (drafts > seen) { seen = drafts; maker.state.value.courseId?.let(go::draft) } }
    if (s.draft != null || s.phase == MakerPhase.Closed || s.phase == MakerPhase.Draft || s.phase == MakerPhase.Saving) return
    AlertDialog(
        onDismissRequest = { if (s.phase != MakerPhase.Waiting) maker.close() },
        modifier = Modifier.widthIn(min = if (com.polylingy.app.ui.LocalCompact.current) 0.dp else 540.dp),
        title = { Text("Make a topic") },
        text = {
            when (s.phase) {
                MakerPhase.Loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.width(22.dp), strokeWidth = 2.dp)
                    Text("Loading…")
                }
                MakerPhase.Waiting -> Waiting()
                else -> Form(maker, s)
            }
        },
        confirmButton = {
            when (s.phase) {
                MakerPhase.Form -> Button(
                    onClick = maker::make,
                    enabled = s.presetId != null && s.courseId != null && s.selection.trim().length >= AiLimits.MIN_SELECTION,
                ) { Text("Make the topic") }
                MakerPhase.Waiting -> OutlinedButton(onClick = maker::cancelWaiting) { Text("Cancel") }
                else -> {}
            }
        },
        dismissButton = { if (s.phase != MakerPhase.Waiting) TextButton(onClick = maker::close) { Text("Close") } },
    )
}

@Composable
private fun Form(maker: TopicMaker, s: MakerState) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("The text the topic is about. You get a draft to look at; nothing is added to your course until you say so.", color = Look.Muted, fontSize = 14.sp)
        OutlinedTextField(
            s.selection, { maker.edit(selection = it.take(AiLimits.MAX_SELECTION)) },
            Modifier.fillMaxWidth().heightIn(min = 110.dp).testTag("ai-selection"),
            label = { Text("Text") },
            supportingText = { Text("${s.selection.trim().length} / ${AiLimits.MAX_SELECTION} · at least ${AiLimits.MIN_SELECTION}") },
        )
        OutlinedTextField(
            s.context, { maker.edit(context = it.take(AiLimits.MAX_CONTEXT)) },
            Modifier.fillMaxWidth().testTag("ai-context"),
            label = { Text("What should the topic focus on? (optional)") },
            supportingText = { Text("${s.context.length} / ${AiLimits.MAX_CONTEXT}") },
        )
        WillBeAddedTo(maker, s)
        PresetChoice(maker, s)
        s.problem?.let { Problem(it, s.detail) }
    }
}

/** "Will be added to": the course, and for a course with units, the unit. */
@Composable
private fun WillBeAddedTo(maker: TopicMaker, s: MakerState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Will be added to", color = Look.Muted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Picker("ai-course", s.target?.courseName ?: "Pick a course", s.targets.map { it.courseName to it.courseId }, maker::chooseCourse, Modifier.weight(1f))
            val units = s.target?.units.orEmpty()
            if (units.isNotEmpty()) Picker("ai-unit", s.unitName ?: "Pick a unit", units.map { it.second to it.first }, maker::chooseUnit, Modifier.weight(1f))
        }
    }
}

@Composable
// The two pickers share the row; a long name is cut with an ellipsis, the arrow stays visible.
private fun <K> Picker(tag: String, current: String, options: List<Pair<String, K>>, onPick: (K) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().testTag(tag)) {
            Text(current, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text(" ▾")
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { (name, id) -> DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onPick(id) }) }
        }
    }
}

@Composable
private fun Waiting() {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); seconds++ } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.testTag("ai-waiting")) {
        CircularProgressIndicator(Modifier.width(26.dp), strokeWidth = 3.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(waitingLine(seconds))
            Text("$seconds s", color = Look.Faint, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Problem(problem: AiProblem, detail: String?) {
    val text = if (problem == AiProblem.NOT_SAVED && detail != null) "${problem.message} ($detail)" else problem.message
    Text(text, Modifier.fillMaxWidth().background(Look.WrongBg, RoundedCornerShape(8.dp)).padding(10.dp), color = Look.Wrong, fontSize = 14.sp)
}

/**
 * The draft of the topic as one page: its title (to rename), the doubts of the checker, the topic's explanation and every exercise, to try
 * like an admin page (nothing is recorded), a note to ask for another draft, and "Add to course". Leaving the page forgets the draft.
 */
@Composable
fun DraftScreen(maker: TopicMaker, course: Course, study: StudyService, images: ImageLoader, go: Navigator) {
    val s by maker.state.collectAsState()
    DisposableEffect(Unit) { onDispose { maker.close() } }
    // Added: the draft is gone, the person goes back to where they were and the message offers "Open".
    LaunchedEffect(s.phase) { if (s.phase == MakerPhase.Closed) go.back() }
    val draft = s.draft ?: return
    val unitId = remember(draft) { Uuid.random() }
    val shown = remember(draft, s.title) {
        val topic = draft.topic.copy(title = s.title.ifBlank { draft.topic.title })
        course.copy(units = listOf(CourseUnit(unitId, "Draft", topics = listOf(topic))), topics = emptyList())
    }
    AdminScreen(
        shown, unitId, draft.topic.id, study, images, go,
        label = "Draft",
        crumbs = listOf("My Courses" to go::courses, course.name to { go.back() }, "Draft" to null),
        description = "Made by the AI from your text. Try the exercises; answers are checked but not recorded. Nothing is added to the course until you press “Add to course”.",
        header = { DraftControls(maker, s) },
    )
    if (s.phase == MakerPhase.Waiting) AlertDialog(
        onDismissRequest = {},
        title = { Text("Making another draft") },
        text = { Waiting() },
        confirmButton = { OutlinedButton(onClick = maker::cancelWaiting) { Text("Cancel") } },
    )
    if (s.phase == MakerPhase.Saving) AlertDialog(
        onDismissRequest = {},
        title = { Text("Adding to the course") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.width(22.dp), strokeWidth = 2.dp)
                Text("Saving on the server and updating the course here…")
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun DraftControls(maker: TopicMaker, s: MakerState) {
    val draft = s.draft ?: return
    Column(Modifier.fillMaxWidth().background(Look.Card, RoundedCornerShape(12.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(s.title, { maker.edit(title = it.take(MAX_TITLE)) }, Modifier.fillMaxWidth().testTag("ai-title"), label = { Text("Topic title") }, singleLine = true)
        if (draft.warnings.isNotEmpty()) Column(Modifier.fillMaxWidth().background(Look.WarnBg, RoundedCornerShape(8.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            draft.warnings.forEach { Text("• $it", color = Look.Warn, fontSize = 14.sp) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Will be added to", color = Look.Muted, fontSize = 13.sp)
            Text(listOfNotNull(s.target?.courseName, s.unitName).joinToString(" › "), fontSize = 13.sp, color = Look.Ink)
        }
        Button(onClick = maker::add, shape = RoundedCornerShape(8.dp), enabled = s.title.isNotBlank()) { Text("Add to course") }
        OutlinedTextField(
            s.note, { maker.edit(note = it.take(AiLimits.MAX_NOTE)) },
            Modifier.fillMaxWidth().testTag("ai-note"),
            label = { Text("What should be different? (optional)") },
            supportingText = { Text("${s.note.length} / ${AiLimits.MAX_NOTE}") },
        )
        s.problem?.let { Problem(it, s.detail) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = maker::change, shape = RoundedCornerShape(8.dp)) { Text("Make another draft") }
            Text("${draft.remainingToday} left today", color = Look.Faint, fontSize = 13.sp)
        }
    }
}

private const val MAX_TITLE = 200

/** After adding: what was added and where, with "Open"; goes away by itself. Over the screen the person came back to. */
@Composable
fun SavedMessage(maker: TopicMaker, go: Navigator, modifier: Modifier = Modifier) {
    val saved by maker.saved.collectAsState()
    val notice = saved ?: return
    LaunchedEffect(notice) { delay(15_000); maker.dismissSaved() }
    Row(
        modifier.padding(16.dp).background(Look.Ink, RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 10.dp).testTag("ai-saved"),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Topic “${notice.title}” added to ${listOfNotNull(notice.courseName, notice.unitName).joinToString(" › ")}.", color = androidx.compose.ui.graphics.Color.White, fontSize = 14.sp)
        TextButton(onClick = { maker.dismissSaved(); go.topic(notice.courseId, notice.topicId) }) { Text("Open", color = androidx.compose.ui.graphics.Color.White) }
        TextButton(onClick = maker::dismissSaved) { Text("✕", color = androidx.compose.ui.graphics.Color(0xFFBBBBBB)) }
    }
}

/** "Preset": always chosen from a list (also when there is only one), with its description under it. */
@Composable
private fun PresetChoice(maker: TopicMaker, s: MakerState) {
    val current = s.presets.firstOrNull { it.id == s.presetId }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Preset", color = Look.Muted, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Picker("ai-preset", current?.title ?: "Pick a preset", s.presets.map { it.title to it.id }, { maker.edit(presetId = it) }, Modifier.weight(1f))
        }
        current?.description?.takeIf { it.isNotBlank() }?.let { Text(it, color = Look.Faint, fontSize = 13.sp) }
    }
}
