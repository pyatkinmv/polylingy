package com.polylingy.app.library

import com.polylingy.app.ui.LocalCoverImages
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.polylingy.app.ui.AppTab
import com.polylingy.app.ui.AppTabs
import com.polylingy.app.ui.CourseMark
import com.polylingy.app.ui.Look
import com.polylingy.app.ui.MessageDialog
import com.polylingy.app.ui.ScrollPage
import com.polylingy.app.ui.Tile
import com.polylingy.client.LibraryAction
import com.polylingy.client.LibraryRow
import com.polylingy.content.compose.ContentColors
import kotlin.uuid.Uuid

/** The Library tab: the courses of the catalog, each with the button its state calls for (docs/i4-design-decisions.md, round 3 and 4). */
@Composable
fun LibraryScreen(viewModel: LibraryViewModel, streak: Int, onCourses: () -> Unit, onStatistics: () -> Unit) {
    val state by viewModel.state.collectAsState()
    var needsApp by remember { mutableStateOf<LibraryRow?>(null) }
    LaunchedEffect(Unit) { viewModel.refresh() }

    Column(Modifier.fillMaxSize()) {
        AppTabs(AppTab.LIBRARY, streak, onCourses = onCourses, onStatistics = onStatistics)
        ScrollPage {
            Text("Library", style = MaterialTheme.typography.headlineMedium)
            Text("Courses from the library. Adding one keeps everything you study on this computer.", color = Look.Muted)
            when {
                state.loading && state.rows.isEmpty() -> Text("Loading the library…", color = Look.Muted)
                state.error != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Can't load the library", fontWeight = FontWeight.SemiBold)
                    Text(state.error.orEmpty(), color = Look.Muted)
                    OutlinedButton(onClick = viewModel::refresh) { Text("Try again") }
                }
                state.rows.isEmpty() -> Text("The library has no courses yet.", color = Look.Muted)
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (row in state.rows) LibraryTile(row, state.progress[row.entry.id], state.failures[row.entry.id], { viewModel.install(row.entry.id) }, { needsApp = row })
                }
            }
        }
    }
    needsApp?.let { row ->
        MessageDialog(
            "Update the app",
            "\"${row.entry.name}\" was made with Polylingy ${row.entry.minAppVersion} or newer. Install the latest version of the app to add it.",
            onDismiss = { needsApp = null },
        )
    }
}

@Composable
private fun LibraryTile(row: LibraryRow, progress: Float?, failure: String?, onInstall: () -> Unit, onNeedsApp: () -> Unit) {
    Tile(onClick = null) {
        CourseMark(row.entry.name, accentOf(row.entry.id), LocalCoverImages.current.ofCatalog(row.entry))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(row.entry.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                failure ?: "Version ${row.entry.version}" + (row.action as? LibraryAction.Update)?.let { " · you have ${it.have}" }.orEmpty(),
                color = if (failure != null) Look.Wrong else Look.Muted, fontSize = 13.sp,
            )
        }
        if (progress != null) Column(Modifier.width(150.dp), horizontalAlignment = Alignment.End) {
            Box(Modifier.fillMaxWidth().padding(top = 4.dp).background(Color(0xFFE4F0E7), RoundedCornerShape(4.dp))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0.03f, 1f)).background(Look.Green, RoundedCornerShape(4.dp)).padding(vertical = 4.dp))
            }
            Text("${(progress * 100).toInt()}%", color = Look.Faint, fontSize = 12.sp)
        } else when (row.action) {
            LibraryAction.Add -> Button(onClick = onInstall, colors = Look.buttonColors()) { Text("Add") }
            is LibraryAction.Update -> Button(onClick = onInstall, colors = Look.buttonColors()) { Text("Update") }
            LibraryAction.Added -> Text("Added", Modifier.background(Color(0xFFE4F0E7), RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 4.dp), color = Color(0xFF1F5A39), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            LibraryAction.NeedsNewerApp -> Button(onClick = onNeedsApp, colors = Look.buttonColors()) { Text("Update the app") }
        }
    }
}

/** A course of the library has no colour of its own yet: one of a few, by its id, so that it stays the same. */
private fun accentOf(id: Uuid): Color {
    val colours = listOf(Color(0xFF2F7A4F), Color(0xFF2D6A8A), Color(0xFF9A4B12), Color(0xFF5B3F7A), Color(0xFF8A5A00))
    return colours[(id.toString().hashCode() and 0x7fffffff) % colours.size]
}
