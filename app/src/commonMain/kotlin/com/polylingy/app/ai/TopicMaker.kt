package com.polylingy.app.ai

import com.polylingy.client.AiException
import com.polylingy.client.AiGateway
import com.polylingy.client.AiLimits
import com.polylingy.client.AiPreset
import com.polylingy.client.AiProblem
import com.polylingy.client.SavedTopic
import com.polylingy.client.TopicDraft
import com.polylingy.client.TopicSaver
import com.polylingy.core.content.Course
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger {}

/** Where making a topic stands (docs/ai-topic-design.md). */
enum class MakerPhase {
    Closed,

    /** The presets are being fetched. */
    Loading,

    /** The form: the text, a focus, the preset and where the topic will go. */
    Form,

    /** A request is out; the person waits (and may cancel). */
    Waiting,

    /** A draft is on its page. */
    Draft,

    /** The draft is being added to the course. */
    Saving,
}

/** A course the topic can go to, with its units (none for a course without units). */
data class Target(val courseId: Uuid, val courseName: String, val units: List<Pair<Uuid, String>>)

/**
 * Everything the form and the draft page show. [problem] is what went wrong last: the person is back in the [MakerPhase.Form], or on the
 * [MakerPhase.Draft] page when asking again or adding failed.
 */
data class MakerState(
    val phase: MakerPhase = MakerPhase.Closed,
    val targets: List<Target> = emptyList(),
    val courseId: Uuid? = null,
    val unitId: Uuid? = null,
    val selection: String = "",
    val context: String = "",
    val presets: List<AiPreset> = emptyList(),
    val presetId: String? = null,
    val problem: AiProblem? = null,
    val detail: String? = null,
    val draft: TopicDraft? = null,
    /** The person's words for a change of the draft. */
    val note: String = "",
    /** The title of the topic, as the person wants it. */
    val title: String = "",
) {
    val target: Target? get() = targets.firstOrNull { it.courseId == courseId }
    val unitName: String? get() = target?.units?.firstOrNull { it.first == unitId }?.second
}

/** A topic that was added: what the message after it says, and where "Open" leads. */
data class SavedNotice(val courseId: Uuid, val topicId: Uuid, val title: String, val courseName: String, val unitName: String?)

/**
 * Making a topic from a text with the server's AI: the form, the waiting, the draft, asking for another one and adding it to a course.
 * One for the whole app, so the dialog (over any screen) and the draft page share it. Calls to the server block, run off the screen's
 * thread, and can be cancelled. Closing forgets the draft.
 */
class TopicMaker(
    private val ai: AiGateway,
    private val saver: TopicSaver,
    private val courses: () -> List<Course>,
    private val scope: CoroutineScope,
    /** False where there is no server: nothing is offered then. */
    val enabled: Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val flow = MutableStateFlow(MakerState())
    val state: StateFlow<MakerState> = flow.asStateFlow()

    private val firstDrafts = MutableStateFlow(0)

    /** Counts the first drafts that arrived (not the changed ones): the screen that sees it grow opens the draft page. */
    val drafts: StateFlow<Int> = firstDrafts.asStateFlow()

    private val savedFlow = MutableStateFlow<SavedNotice?>(null)

    /** The last topic added, until [dismissSaved]. */
    val saved: StateFlow<SavedNotice?> = savedFlow.asStateFlow()

    private var job: Job? = null

    /** Opens the form for the course [courseId] (the one the person is in), with [selection] in it. */
    fun open(courseId: Uuid, selection: String = "") {
        job?.cancel()
        val targets = courses().sortedBy { it.name.lowercase() }.map { c -> Target(c.id, c.name, c.units.map { it.id to it.title }) }
        val course = targets.firstOrNull { it.courseId == courseId } ?: targets.firstOrNull()
        flow.value = MakerState(
            MakerPhase.Loading, targets, course?.courseId, course?.units?.firstOrNull()?.first,
            selection = selection.trim().take(AiLimits.MAX_SELECTION),
        )
        job = scope.launch {
            runCatching { withContext(io) { runInterruptible { ai.presets() } } }
                .onSuccess { presets ->
                    flow.update { it.copy(phase = MakerPhase.Form, presets = presets, presetId = presets.firstOrNull()?.id, problem = if (presets.isEmpty()) AiProblem.NOT_FOUND else null) }
                }
                .onFailure { e -> if (e !is CancellationException) flow.update { it.copy(phase = MakerPhase.Form, problem = problemOf(e).first, detail = problemOf(e).second) } }
        }
    }

    fun edit(selection: String? = null, context: String? = null, presetId: String? = null, note: String? = null, title: String? = null) = flow.update {
        it.copy(selection = selection ?: it.selection, context = context ?: it.context, presetId = presetId ?: it.presetId, note = note ?: it.note, title = title ?: it.title)
    }

    /** Where the topic will go: another course (the first of its units), or another unit of this one. */
    fun chooseCourse(courseId: Uuid) = flow.update { s ->
        val target = s.targets.firstOrNull { it.courseId == courseId } ?: return@update s
        s.copy(courseId = courseId, unitId = target.units.firstOrNull()?.first, problem = null)
    }

    fun chooseUnit(unitId: Uuid) = flow.update { it.copy(unitId = unitId) }

    /** Sends the form: the first draft. */
    fun make() {
        val s = flow.value
        run(s, previous = null, note = null)
    }

    /** Asks for another draft: the one on screen goes with [MakerState.note]. */
    fun change() {
        val s = flow.value
        val previous = s.draft ?: return
        run(s, previous, s.note)
    }

    private fun run(s: MakerState, previous: TopicDraft?, note: String?) {
        val preset = s.presetId ?: return
        val courseId = s.courseId ?: return
        job?.cancel()
        flow.update { it.copy(phase = MakerPhase.Waiting, problem = null, detail = null) }
        log.info { "Asks the AI for a topic (preset $preset, ${s.selection.length} characters${if (previous != null) ", a change of the draft" else ""})" }
        job = scope.launch {
            runCatching { withContext(io) { runInterruptible { ai.draft(courseId, s.unitId, preset, s.selection, s.context, previous, note) } } }
                .onSuccess { draft ->
                    flow.update { it.copy(phase = MakerPhase.Draft, draft = draft, note = "", title = if (previous == null) draft.topic.title else it.title, problem = null, detail = null) }
                    if (previous == null) firstDrafts.update { it + 1 }
                }
                .onFailure { e ->
                    if (e is CancellationException) return@onFailure
                    val (problem, detail) = problemOf(e)
                    log.warn { "The AI didn't make a topic: ${e.message}" }
                    flow.update { it.copy(phase = if (previous != null) MakerPhase.Draft else MakerPhase.Form, problem = problem, detail = detail) }
                }
        }
    }

    /** Stops waiting: back to where the person was. The server may still count the request. */
    fun cancelWaiting() {
        if (flow.value.phase != MakerPhase.Waiting) return
        job?.cancel()
        flow.update { it.copy(phase = if (it.draft != null) MakerPhase.Draft else MakerPhase.Form, problem = null, detail = null) }
    }

    /** Adds the draft to the chosen course; on success the draft is gone and [saved] says what was added. */
    fun add() {
        val s = flow.value
        val draft = s.draft ?: return
        val courseId = s.courseId ?: return
        job?.cancel()
        flow.update { it.copy(phase = MakerPhase.Saving, problem = null, detail = null) }
        log.info { "Adds the draft topic to course $courseId" }
        job = scope.launch {
            runCatching { withContext(io) { saver.add(courseId, s.unitId, draft, s.title) } }
                .onSuccess { done: SavedTopic ->
                    savedFlow.value = SavedNotice(done.courseId, done.topicId, s.title.trim().ifEmpty { draft.topic.title }, s.target?.courseName.orEmpty(), s.unitName)
                    flow.value = MakerState()
                }
                .onFailure { e ->
                    if (e is CancellationException) return@onFailure
                    val (problem, detail) = problemOf(e)
                    log.warn { "The topic wasn't added: ${e.message}" }
                    flow.update { it.copy(phase = MakerPhase.Draft, problem = problem, detail = detail) }
                }
        }
    }

    fun dismissSaved() { savedFlow.value = null }

    /** Closes everything; the draft is forgotten. */
    fun close() {
        job?.cancel()
        flow.value = MakerState()
    }

    private fun problemOf(e: Throwable): Pair<AiProblem, String?> = when (e) {
        is AiException -> e.problem to e.detail
        else -> {
            log.warn(e) { "Unexpected failure while using the AI" }
            AiProblem.OTHER to null
        }
    }
}
