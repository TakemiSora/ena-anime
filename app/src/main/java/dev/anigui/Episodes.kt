package dev.anigui

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class EpisodeState(
    val show: Show,
    val numbers: List<String> = emptyList(),
    val number: String? = null,
    val modes: Set<AudioMode> = emptySet(),
    val preferred: AudioMode? = null,
    val loading: Boolean = true,
    val error: String? = null
) {
    val nextNumber get() = numbers.indexOf(number).takeIf { it >= 0 }?.let { numbers.getOrNull(it + 1) }
    val previousNumber get() = numbers.indexOf(number).takeIf { it > 0 }?.let { numbers.getOrNull(it - 1) }
    val selectedMode get() = preferred?.takeIf { it in modes }
}

// Only availability is retained. Playback must resolve fresh sources for the exact selection.
internal class Episodes(
    private val scope: CoroutineScope,
    private val watch: suspend (Selection) -> String,
    private val parser: CoroutineDispatcher = Dispatchers.Default,
    private val downloads: () -> List<OfflineEpisode> = { emptyList() },
    private val onLanguage: (AudioMode) -> Unit = {}
) {
    private val mutable = MutableStateFlow<EpisodeState?>(null)
    val state = mutable.asStateFlow()
    private var job: Job? = null

    fun open(show: Show?, preferred: AudioMode? = null, startAt: String? = null) {
        job?.cancel()
        mutable.value = null
        if (show != null) load(EpisodeState(show, number = startAt, preferred = preferred))
    }

    fun choose(number: String) {
        val current = mutable.value ?: return
        if (number !in current.numbers || number == current.number) return
        load(current.copy(number = number))
    }

    fun language(mode: AudioMode) {
        val current = mutable.value ?: return
        if (mode !in current.modes) return
        mutable.value = current.copy(preferred = mode)
        onLanguage(mode)
    }

    suspend fun resolve(selection: Selection, mode: AudioMode): List<Source> {
        val page = watch(selection)
        val sources = withContext(parser) { parseSources(page).candidates(mode) }
        return withContext(Dispatchers.IO) {
            sources.map { source ->
                val english = source.captions.firstOrNull { it.language == "en" }
                    ?: source.captions.firstOrNull()
                if (english == null) source else {
                    val mime = sniffCaptionMime(source, english)
                    source.withCaptions(source.captions.map { it.copy(mime = mime) })
                }
            }
        }
    }

    fun retry() {
        mutable.value?.takeIf { it.error != null }?.let { load(it) }
    }

    private fun load(previous: EpisodeState) {
        job?.cancel()
        val pending = previous.copy(modes = emptySet(), loading = true, error = null)
        mutable.value = pending
        job = scope.launch {
            var current = pending
            val outcome = try {
                val requested = pending.number ?: "1"
                val page = watch(Selection(pending.show, requested))
                ensureActive()
                if (pending.numbers.isEmpty()) {
                    val numbers = withContext(parser) { parseEpisodes(pending.show, page).map { it.number } }
                    current = pending.copy(numbers = numbers, number = requested.takeIf { it in numbers } ?: numbers.first())
                    mutable.value = current
                }
                val number = checkNotNull(current.number)
                val selectedPage = if (number == requested) page else watch(Selection(current.show, number))
                val modes = withContext(parser) { parseSources(selectedPage).map { it.mode }.toSet() }
                current.copy(
                    loading = false, modes = modes,
                    preferred = current.preferred ?: modes.firstOrNull(),
                    error = if (modes.isEmpty()) "No streams listed for episode $number." else null
                )
            } catch (failure: IOException) {
                val message = when (failure) {
                    is HttpFailure -> "Catalog request failed (HTTP ${failure.status}). Try again later."
                    is SocketTimeoutException -> "Request timed out. Check your connection."
                    is PageChanged -> if (current.number == null) "Couldn’t read the episode list."
                        else "Couldn’t read languages for episode ${current.number}."
                    else -> "Couldn’t reach the catalog. Check your connection."
                }
                current.copy(loading = false, error = message)
            }
            ensureActive()
            val local = downloads().filter { it.source != null && it.selection.show.key == current.show.key }
            val number = outcome.number ?: local.firstOrNull()?.selection?.number
            val savedModes = local.filter { it.selection.number == number }.map { it.mode }
            mutable.value = if (savedModes.isEmpty()) outcome else outcome.copy(
                number = number, error = null,
                numbers = outcome.numbers.ifEmpty { local.map { it.selection.number }.distinct().sortedBy { it.toDoubleOrNull() } },
                modes = outcome.modes + savedModes,
                preferred = outcome.preferred?.takeIf { it in savedModes } ?: savedModes.first()
            )
        }
    }
}

private fun sniffCaptionMime(source: Source, caption: Caption): String {
    val connection = runCatching { URL(caption.url).openConnection() as HttpURLConnection }.getOrNull()
        ?: return caption.mime
    return try {
        connection.connectTimeout = 3500
        connection.readTimeout = 5000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Range", "bytes=0-2047")
        source.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        if (connection.responseCode !in 200..299) return caption.mime
        val sample = connection.inputStream.use { input ->
            val bytes = ByteArray(4096)
            val count = input.read(bytes)
            if (count <= 0) "" else String(bytes, 0, count, Charsets.UTF_8)
        }
        captionMime(sample, caption.mime)
    } catch (_: IOException) {
        caption.mime
    } finally {
        connection.disconnect()
    }
}
