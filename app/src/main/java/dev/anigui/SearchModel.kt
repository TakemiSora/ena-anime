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
    private val lookup: suspend (String) -> List<Show>
) : ViewModel() {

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

    private val selection = MutableStateFlow<Show?>(null)
    val selected = selection.asStateFlow()

    init {
        if (handle.get<Boolean>("submitted") == true) startSearch(state.value.query)
    }

    val episodes = Episodes(viewModelScope, watch, onLanguage = { mode ->
        update { it.copy(audio = mode) }
    })

    fun select(show: Show?) {
        if (selection.value == show) return
        selection.value = show
        episodes.open(show, preferences.value.audio)
    }

    fun openResult(show: Show) {
        val query = state.value.query
        update { it.rememberQuery(query) }
        select(show)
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
                startSearch(state.value.query, automatic = true)
            }
        }
    }

    fun submit(text: String = state.value.query) {
        val query = text.trim()
        if (query.isEmpty()) return edit("")
        update { it.rememberQuery(query) }
        pending?.cancel()
        val current = state.value
        if (current.query.trim() == query &&
            (current.results is Results.Loading || current.results is Results.Ready)) return
        select(null)
        startSearch(query)
    }

    private fun startSearch(text: String, automatic: Boolean = false) {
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
            if (automatic && result is Results.Ready && preferences.value.automatic) {
                update { if (it.automatic) it.rememberQuery(query) else it }
            }
            mutable.value = state.value.copy(results = result)
        }
    }
}
