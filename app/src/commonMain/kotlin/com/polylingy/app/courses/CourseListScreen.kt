package com.polylingy.app.courses

import com.polylingy.app.ui.LocalCoverImages
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polylingy.app.APP_VERSION_LABEL
import com.polylingy.app.course.markColour
import com.polylingy.app.ui.AppTab
import com.polylingy.app.ui.AppTabs
import com.polylingy.app.ui.ConfirmDialog
import com.polylingy.app.ui.CourseMark
import com.polylingy.app.ui.Look
import com.polylingy.app.ui.LocalBuildNote
import com.polylingy.app.ui.MenuItem
import com.polylingy.app.ui.MoreMenu
import com.polylingy.app.ui.MessageDialog
import com.polylingy.app.ui.Page
import com.polylingy.app.ui.ScrollPage
import com.polylingy.app.ui.CardProgress
import com.polylingy.app.ui.Tile
import com.polylingy.client.BrokenCourse
import com.polylingy.content.Problem
import com.polylingy.content.compose.annotated
import com.polylingy.core.content.Course
import kotlinx.datetime.LocalDate
import kotlin.uuid.Uuid

private sealed interface CourseDialog {
    data class Remove(val id: Uuid, val name: String) : CourseDialog
    data class Message(val title: String, val text: String) : CourseDialog
}

/** At most this many problems are listed in a dialog; the full list is in the log. */
private const val SHOWN_PROBLEMS = 15

@Composable
fun CourseListScreen(viewModel: CourseListViewModel, today: LocalDate, onOpen: (Uuid) -> Unit, onSettings: (Uuid) -> Unit, onAdmin: (Uuid) -> Unit = {}, onStatistics: () -> Unit = {}, onLibrary: () -> Unit = {}) {
    val streak by viewModel.streakDays.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val broken by viewModel.broken.collectAsState()
    val updates by viewModel.updates.collectAsState()
    val updating by viewModel.updating.collectAsState()
    val gone by viewModel.gone.collectAsState()
    val updateFailure by viewModel.updateFailure.collectAsState()
    var dialog by remember { mutableStateOf<CourseDialog?>(null) }
    val close = { dialog = null }
    val versionNote = LocalBuildNote.current?.let { "$APP_VERSION_LABEL ($it)" } ?: APP_VERSION_LABEL

    // Also after each sync: it may have added or removed a course.
    val synced = com.polylingy.app.account.LocalAccount.current?.state?.collectAsState()?.value?.lastSynced
    LaunchedEffect(synced) { viewModel.refresh() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppTabs(AppTab.COURSES, streak, onCourses = {}, onStatistics = onStatistics, onLibrary = onLibrary)
            ScrollPage {
                Text("My Courses", style = MaterialTheme.typography.headlineMedium)
                if (courses.isEmpty() && broken.isEmpty()) Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("No courses yet", style = MaterialTheme.typography.titleLarge)
                    Text("Courses come from the Library. Pick one to start.", color = Look.Muted)
                    androidx.compose.material3.Button(onClick = onLibrary, colors = Look.buttonColors()) { Text("Open the Library") }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (row in courses) CourseTile(
                        row,
                        today,
                        newerVersion = updates[row.course.id],
                        updating = row.course.id in updating,
                        gone = row.course.id in gone,
                        onUpdate = { viewModel.update(row.course.id) },
                        onOpen = { onOpen(row.course.id) },
                        onSettings = { onSettings(row.course.id) },
                        onAdmin = { onAdmin(row.course.id) },
                        onRemove = { dialog = CourseDialog.Remove(row.course.id, row.course.name) },
                    )
                    for (course in broken) BrokenTile(
                        course,
                        onShow = { dialog = CourseDialog.Message("Can't open \"${course.label}\"", problemList(course.problems)) },
                        onRemove = { dialog = CourseDialog.Remove(course.id, course.label) },
                    )
                    if (com.polylingy.app.ui.LocalCompact.current) Text(versionNote, Modifier.padding(top = 6.dp), color = Look.Faint, fontSize = 11.sp)
                }
            }
        }
        // On a phone the version would lie over the last card, so there it is the last line of the page instead.
        if (!com.polylingy.app.ui.LocalCompact.current) Text(versionNote, Modifier.align(Alignment.BottomStart).padding(horizontal = 32.dp, vertical = 12.dp), color = Look.Faint, fontSize = 11.sp)
    }

    when (val d = dialog) {
        null -> {}
        is CourseDialog.Remove -> ConfirmDialog(
            "Remove from my courses",
            "Remove \"${d.name}\" from your courses? It disappears on every device you are signed in on. Your progress stays; you can add the course again from the Library.",
            onConfirm = { viewModel.delete(d.id); close() },
            onDismiss = close,
        )
        is CourseDialog.Message -> MessageDialog(d.title, d.text, onDismiss = close)
    }
    updateFailure?.let { (name, why) -> MessageDialog("Couldn't update \"$name\"", why, onDismiss = viewModel::dismissUpdateFailure) }
}

@Composable
private fun CourseTile(row: CourseRow, today: LocalDate, newerVersion: Int?, updating: Boolean, gone: Boolean, onUpdate: () -> Unit, onOpen: () -> Unit, onSettings: () -> Unit, onAdmin: () -> Unit, onRemove: () -> Unit) {
    val course = row.course
    Tile(onClick = onOpen) {
        CourseMark(course.name, course.markColour(), LocalCoverImages.current.ofCourse(course))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(course.name, style = MaterialTheme.typography.titleMedium, maxLines = if (com.polylingy.app.ui.LocalCompact.current) 2 else 1, overflow = TextOverflow.Ellipsis)
            course.description?.let {
                Text(it.annotated(), style = MaterialTheme.typography.bodyMedium, color = Look.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            com.polylingy.app.ui.CompactProgressLine(row.counts)
        }
        if (newerVersion != null || updating) UpdateBadge(newerVersion, updating, onUpdate) else if (gone) GoneBadge()
        CardProgress(row.counts)
        MoreMenu(
            listOf(
                MenuItem("Admin", action = onAdmin),
                MenuItem("Study settings…", action = onSettings),
                MenuItem("Remove from my courses", danger = true, action = onRemove),
            ),
        )
    }
}

/**
 * The arrows on a tile of a course that the library has a newer version of (round 2, D3): a click updates it, its progress stays. The
 * tooltip opens above, so it never covers the icon.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun UpdateBadge(version: Int?, updating: Boolean, onClick: () -> Unit) {
    if (updating) {
        Text("Updating…", color = Look.Muted, fontSize = 13.sp)
        return
    }
    androidx.compose.material3.TooltipBox(
        positionProvider = androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider(androidx.compose.material3.TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text("Version $version is in the library. Click to update; your progress stays.") } },
        state = androidx.compose.material3.rememberTooltipState(),
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(Look.Green.copy(alpha = 0.12f)).clickable(onClick = onClick)
                .semantics { contentDescription = "Update to version $version" },
            contentAlignment = Alignment.Center,
        ) { Text("↻", color = Look.Green, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
    }
}

/** A course that came from the library and isn't in it any more (round 4, I2): it stays here with its progress. The tooltip opens above the "!". */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun GoneBadge() {
    androidx.compose.material3.TooltipBox(
        positionProvider = androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider(androidx.compose.material3.TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text("No longer in the library. It stays on this device, your progress is kept.") } },
        state = androidx.compose.material3.rememberTooltipState(),
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(Look.WarnBg).semantics { contentDescription = "No longer in the library" },
            contentAlignment = Alignment.Center,
        ) { Text("!", color = Look.Warn, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
    }
}

private val BrokenCourse.label: String get() = name ?: "Unknown course"

/** A stored course this version can't read: what is wrong, and a way to remove it. */
@Composable
private fun BrokenTile(course: BrokenCourse, onShow: () -> Unit, onRemove: () -> Unit) {
    Tile(onClick = onShow) {
        Box(Modifier.size(42.dp).background(Look.WrongBg, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Text("!", color = Look.Wrong, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(course.label, style = MaterialTheme.typography.titleMedium)
            Text("Can't open this course", color = Look.Wrong, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            course.problems.firstOrNull()?.let { Text(it.toString(), color = Look.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        MoreMenu(listOf(MenuItem("Show problems", action = onShow), MenuItem("Remove", danger = true, action = onRemove)))
    }
}

private fun problemList(problems: List<Problem>): String {
    val shown = problems.take(SHOWN_PROBLEMS).joinToString("\n") { "• $it" }
    val more = problems.size - SHOWN_PROBLEMS
    return if (more > 0) "$shown\n…and $more more" else shown
}
