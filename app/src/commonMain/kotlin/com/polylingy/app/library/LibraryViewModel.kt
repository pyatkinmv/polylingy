package com.polylingy.app.library

import com.polylingy.client.CatalogEntry
import androidx.lifecycle.ViewModel
import com.polylingy.client.Library
import com.polylingy.client.LibraryRow
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger {}

/** What the Library tab shows. */
data class LibraryUi(
    val loading: Boolean = true,
    val rows: List<LibraryRow> = emptyList(),
    /** Why the catalog couldn't be loaded; the list is then empty. */
    val error: String? = null,
    /** Courses being added or updated, with how much of the download is done (0 to 1). */
    val progress: Map<Uuid, Float> = emptyMap(),
    /** Why adding or updating a course failed, by course. */
    val failures: Map<Uuid, String> = emptyMap(),
)

class LibraryViewModel(
    private val library: Library,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Fetches the covers of the courses shown (off the screen's thread); they appear on the tiles as they come. */
    private val prepareCovers: (List<CatalogEntry>) -> Unit = {},
) : ViewModel() {
    // Its own scope: the desktop has no Main dispatcher, and the state flow takes updates from any thread.
    private val scope = CoroutineScope(SupervisorJob() + io)

    override fun onCleared() = scope.cancel()

    private val _state = MutableStateFlow(LibraryUi())
    val state: StateFlow<LibraryUi> = _state.asStateFlow()

    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        scope.launch {
            try {
                val rows = withContext(io) { library.rows() }
                _state.update { it.copy(loading = false, rows = rows) }
                withContext(io) { runCatching { prepareCovers(rows.map { it.entry }) } }
            } catch (e: Exception) {
                log.info(e) { "The library couldn't be loaded" }
                _state.update { it.copy(loading = false, rows = emptyList(), error = e.message ?: "Can't load the library") }
            }
        }
    }

    /** Adds the course, or brings it to the library's latest version; the row shows its progress and then its new state. */
    fun install(id: Uuid) {
        if (id in _state.value.progress) return
        _state.update { it.copy(progress = it.progress + (id to 0f), failures = it.failures - id) }
        scope.launch {
            try {
                withContext(io) { library.install(id) { p -> _state.update { s -> if (id in s.progress) s.copy(progress = s.progress + (id to p)) else s } } }
                val rows = withContext(io) { library.rows() }
                _state.update { it.copy(rows = rows, progress = it.progress - id) }
            } catch (e: Exception) {
                log.warn(e) { "Course $id couldn't be added" }
                _state.update { it.copy(progress = it.progress - id, failures = it.failures + (id to (e.message ?: "Couldn't add the course"))) }
            }
        }
    }
}
