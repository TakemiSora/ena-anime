package dev.anigui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val lookup: suspend (String) -> List<Show>
) : ViewModel() {
    constructor(handle: SavedStateHandle) : this(handle, lookup = Miruro()::search)

    private val mutable = MutableStateFlow(SearchState(handle["query"] ?: ""))
    val state = mutable.asStateFlow()
    private var request: Job? = null
    private val favorites = MutableStateFlow<List<Show>>(emptyList())
    val saved = favorites.asStateFlow()
    private val selection = MutableStateFlow<Show?>(null)
    val selected = selection.asStateFlow()

    init {
        if (handle.get<Boolean>("submitted") == true) submit()
    }

    val episodes = Episodes(viewModelScope, watch)

    fun select(show: Show?) {
        if (selection.value == show) return
        selection.value = show
        episodes.open(show)
    }

    fun toggle(show: Show) {
        val current = favorites.value
        favorites.value = if (current.any { it.key == show.key }) {
            current.filterNot { it.key == show.key }
        } else current + show
    }

    fun edit(query: String) {
        request?.cancel()
        select(null)
        handle["submitted"] = false
        handle["query"] = query
        mutable.value = SearchState(query)
    }

    fun submit(text: String = state.value.query) {
        val query = text.trim()
        if (query.isEmpty()) return edit("")
        if (state.value == SearchState(query, Results.Loading)) return
        edit(query)
        handle["submitted"] = true
        mutable.value = SearchState(query, Results.Loading)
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
            mutable.value = SearchState(query, result)
        }
    }
}
