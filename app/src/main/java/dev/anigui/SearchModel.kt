package dev.anigui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal sealed interface Results {
    data object Idle : Results
    data object Loading : Results
    data class Ready(val shows: List<Show>) : Results
    data class Failed(val message: String) : Results
}

internal data class SearchState(val query: String, val results: Results = Results.Idle)

internal class SearchModel(
    private val handle: SavedStateHandle,
    watch: suspend (Selection) -> String = Miruro()::watch,
    private val library: Library = Library(),
    downloads: () -> List<OfflineEpisode> = { emptyList() },
    private val recommendations: (suspend () -> List<Show>)? = null,
    private val lookup: suspend (String) -> List<Show>
) : ViewModel() {

    private val feed = MutableStateFlow<Results>(Results.Idle)
    val featured = feed.asStateFlow()

    fun refresh() {
        val load = recommendations ?: return
        if (feed.value == Results.Loading) return
        feed.value = Results.Loading
        viewModelScope.launch {
            feed.value = try {
                Results.Ready(load())
            } catch (_: IOException) {
                Results.Failed("Couldn’t load featured anime. You can still search.")
            }
        }
    }

    private val mutable = MutableStateFlow(SearchState(handle["query"] ?: ""))
    val state = mutable.asStateFlow()
    private var pending: Job? = null
    private var request: Job? = null
    val storageError = MutableStateFlow(false)
    val preferences = library.data.catch {
        if (it !is IOException && it !is org.json.JSONException) throw it
        storageError.value = true
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LibraryState())

    fun update(transform: (LibraryState) -> LibraryState) {
        viewModelScope.launch {
            try {
                library.change(transform)
            } catch (_: IOException) {
                storageError.value = true
            } catch (_: org.json.JSONException) {
                storageError.value = true
            }
        }
    }

    private var artworkRequest: Job? = null
    private val selection = MutableStateFlow<Show?>(null)
    val selected = selection.asStateFlow()

    init {
        refresh()
        if (handle.get<Boolean>("submitted") == true) startSearch(state.value.query)
    }

    val episodes = Episodes(viewModelScope, watch, downloads = downloads, onLanguage = { mode ->
        update { it.copy(audio = mode) }
    })

    fun select(show: Show?) = select(show, show?.let { preferences.value.lastEpisode(it.key) })

    private fun select(show: Show?, startAt: String?) {
        if (selection.value == show) return
        if (show != null) update { it.opened(show) }
        selection.value = show
        episodes.open(show, preferences.value.audio, startAt)
        artworkRequest?.cancel()
        // Older library entries have no artwork. Resolve only the series the user opens.
        if (show != null && recommendations != null && show.cover == null && show.banner == null) {
            artworkRequest = viewModelScope.launch {
                val match = try {
                    lookup(show.title).firstOrNull { it.key == show.key }
                } catch (_: IOException) { null } ?: return@launch
                ensureActive()
                val updated = show.copy(cover = match.cover, banner = match.banner)
                selection.value = updated
                update { library ->
                    fun enrich(rows: List<Show>) = rows.map { if (it.key == show.key) updated else it }
                    library.copy(shows = enrich(library.shows), recent = enrich(library.recent))
                }
            }
        }
    }

    fun resume(selection: Selection) {
        if (this.selection.value != selection.show) {
            select(selection.show, selection.number)
        } else episodes.open(selection.show, preferences.value.audio, selection.number)
    }

    fun toggle(show: Show) = update { it.toggle(show) }

    fun edit(query: String) {
        val previous = state.value
        if (query == previous.query) return
        select(null)
        handle["query"] = query
        if (query.trim() == previous.query.trim()) {
            mutable.value = previous.copy(query = query)
            return
        }
        pending?.cancel()
        request?.cancel()
        handle["submitted"] = false
        mutable.value = SearchState(query)
        if (query.isNotBlank()) {
            pending = viewModelScope.launch {
                delay(500)
                startSearch(state.value.query)
            }
        }
    }

    fun submit(text: String = state.value.query) {
        val query = text.trim()
        if (query.isEmpty()) return edit("")
        pending?.cancel()
        val current = state.value
        if (current.query.trim() == query &&
            (current.results is Results.Loading || current.results is Results.Ready)) return
        select(null)
        startSearch(query)
    }

    private fun startSearch(text: String) {
        request?.cancel()
        val query = text.trim()
        handle["query"] = text
        handle["submitted"] = true
        mutable.value = SearchState(text, Results.Loading)
        request = viewModelScope.launch {
            val result = try {
                Results.Ready(lookup(query))
            } catch (e: IOException) {
                Results.Failed(when (e) {
                    is HttpFailure -> when (e.status) {
                        403 -> "The catalog declined this request. Try again later."
                        429 -> "Too many searches. Wait a moment before trying again."
                        else -> "The catalog is unavailable (HTTP ${e.status})."
                    }
                    is PageChanged -> "The catalog returned an unfamiliar page."
                    is SocketTimeoutException -> "Search timed out. Try again."
                    else -> "Couldn’t reach the catalog. Check your connection."
                })
            }
            ensureActive()
            mutable.value = state.value.copy(results = result)
        }
    }
}
