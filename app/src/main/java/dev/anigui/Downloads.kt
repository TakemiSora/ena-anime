@file:Suppress("DEPRECATION")
package dev.anigui

import android.net.Uri
import androidx.media3.common.*
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.*
import androidx.media3.exoplayer.hls.offline.HlsDownloader
import androidx.media3.exoplayer.hls.playlist.*
import androidx.media3.exoplayer.offline.*
import androidx.media3.exoplayer.upstream.ParsingLoadable
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class OfflineEpisode(
    val dir: File, val selection: Selection, val mode: AudioMode,
    val status: String = "Queued", val bytes: Long = 0, val percent: Int? = null,
    val source: Source? = null, val keys: List<StreamKey> = emptyList(), val pick: DownloadPick = DownloadPick()
) {
    val media get() = File(dir, "media")
    val active get() = status in listOf("Queued", "Connecting", "Downloading", "Reconnecting")
    fun matches(s: Selection, m: AudioMode) = selection.show.key == s.show.key &&
        selection.number == s.number && mode == m

    fun store() {
        val json = JSONObject().put("id", selection.show.key).put("title", selection.show.title)
            .put("number", selection.number).put("mode", mode.name).put("paused", status == "Paused")
        with(selection.show) {
            json.put("format", format).put("year", year).put("count", episodeCount)
                .put("cover", cover).put("banner", banner).put("aniId", aniListId)
        }
        json.put("quality", pick.quality).put("audio", pick.audio).put("sub", pick.subtitle)
        source?.let { video ->
            json.put("uri", video.address).put("hls", video.hls)
                .put("keys", JSONArray(keys.map { "${it.groupIndex}/${it.streamIndex}" }))
                .put("captions", JSONArray(video.captions.map {
                    JSONArray(listOf(it.language, it.label, it.url, it.mime))
                }))
        }
        val temp = File(dir, "pending")
        temp.writeText(json.toString())
        if (!temp.renameTo(File(dir, "episode"))) throw IOException()
    }
}

private fun readEpisode(dir: File): OfflineEpisode {
    val json = JSONObject(File(dir, "episode").readText())
    val selection = Selection(Show(json.getString("id"), json.optInt("aniId").takeIf { it > 0 },
        json.getString("title"), json.optString("format").ifBlank { null }, json.optInt("year").takeIf { it > 0 },
        json.optInt("count").takeIf { it > 0 }, json.optString("cover").ifBlank { null },
        json.optString("banner").ifBlank { null }), json.getString("number"))
    val mode = AudioMode.valueOf(json.getString("mode"))
    val item = OfflineEpisode(dir, selection, mode, if (json.optBoolean("paused")) "Paused" else "Interrupted", dir.walk().filter { it.isFile }.sumOf { it.length() },
        pick = DownloadPick(json.optString("quality"), json.optString("audio"), json.optString("sub")))
    if (!json.has("uri") || !item.media.isDirectory) return item
    val captions = json.getJSONArray("captions")
    val keys = json.getJSONArray("keys")
    return item.copy(status = "Ready", source = Source(mode, json.getString("uri"), json.getBoolean("hls"),
        emptyMap(), List(captions.length()) {
            val row = captions.getJSONArray(it)
            Caption(row.getString(0), row.getString(1), row.getString(2), row.getString(3))
        }), keys = List(keys.length()) {
            val pair = keys.getString(it).split('/')
            StreamKey(0, pair[0].toInt(), pair[1].toInt())
        })
}

private const val RESERVE = 150L * 1024 * 1024

// Admission changes affect queued work without interrupting transfers already writing to disk.
internal class TransferSlots {
    private data class State(val limit: Int = 2, val running: Int = 0)
    private val state = MutableStateFlow(State())
    fun limit(count: Int) = state.update { it.copy(limit = count.coerceIn(1, 10)) }

    suspend fun <T> run(block: suspend () -> T): T {
        while (true) {
            val available = state.first { it.running < it.limit }
            if (state.compareAndSet(available, available.copy(running = available.running + 1))) break
        }
        try {
            currentCoroutineContext().ensureActive()
            return block()
        } finally {
            state.update { it.copy(running = it.running - 1) }
        }
    }
}

internal suspend fun <T> retryNetwork(waiting: (Int) -> Unit, block: suspend () -> T): T {
    var retries = 0
    while (true) {
        try {
            return block()
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            if (retries == 5) throw failure
            waiting(retries)
            delay(1000L shl retries++)
        }
    }
}

internal fun List<OfflineEpisode>.localCopy(selection: Selection, mode: AudioMode) =
    firstOrNull { it.source != null && it.matches(selection, mode) }

internal class Downloads(private val root: File, private val notice: (OfflineEpisode, Boolean) -> Unit = { _, _ -> }) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = TransferSlots()
    fun setLimit(count: Int) = queue.limit(count)
    private val streams = java.util.concurrent.ConcurrentHashMap<File, Source>()
    private val jobs = mutableMapOf<File, Job>()
    private val rows = MutableStateFlow<List<OfflineEpisode>>(emptyList())
    val items = rows.asStateFlow()
    val free = MutableStateFlow(0L)
    private val loaded = scope.launch {
        root.mkdirs()
        rows.value = root.listFiles().orEmpty().filter { it.isDirectory }.mapNotNull {
            try { readEpisode(it) } catch (_: Exception) { it.deleteRecursively(); null }
        }.sortedByDescending { it.dir.lastModified() }
        free.value = root.usableSpace
    }

    fun refresh() { scope.launch { free.value = root.usableSpace } }

    private fun publish(item: OfflineEpisode) {
        notice(item, false)
        rows.update { list -> list.map { if (it.dir == item.dir) item else it } }
        free.value = root.usableSpace
    }

    @Synchronized
    fun enqueue(selection: Selection, mode: AudioMode, episodes: Episodes, pick: DownloadPick = DownloadPick()) {
        val item = OfflineEpisode(File(root, UUID.randomUUID().toString()), selection, mode, pick = pick)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            loaded.join()
            synchronized(this@Downloads) {
                if (rows.value.any { it.matches(selection, mode) }) return@launch
                rows.update { listOf(item) + it }
            }
            transfer(item, episodes)
        }
        jobs[item.dir] = job
        job.invokeOnCompletion { synchronized(this) { jobs.remove(item.dir, job) } }
        job.start()
    }

    private fun latest(item: OfflineEpisode) = rows.value.find { it.dir == item.dir } ?: item

    // Wait for the previous writer to release SimpleCache before reopening or deleting it.
    @Synchronized
    private fun replace(item: OfflineEpisode, action: suspend (OfflineEpisode) -> Unit) {
        val previous = jobs[item.dir]
        previous?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            withContext(NonCancellable) { previous?.join() }
            ensureActive()
            rows.value.find { it.dir == item.dir }?.let { action(it) }
        }
        jobs[item.dir] = job
        job.invokeOnCompletion { synchronized(this) { jobs.remove(item.dir, job) } }
        job.start()
    }

    fun pause(item: OfflineEpisode) = replace(item) { current ->
        if (current.source == null) {
            val paused = current.copy(status = "Paused", bytes = current.dir.walk().filter { it.isFile }.sumOf { it.length() })
            current.dir.mkdirs()
            try { paused.store() } catch (_: IOException) { /* Keep partial data available in this session. */ }
            publish(paused)
        }
    }

    fun resume(item: OfflineEpisode, episodes: Episodes) = replace(item) { current ->
        if (current.source == null) {
            val queued = current.copy(status = "Queued")
            publish(queued)
            transfer(queued, episodes)
        }
    }

    fun remove(item: OfflineEpisode) = replace(item) { current ->
        notice(current, true)
        streams.remove(current.dir)
        if (!current.dir.deleteRecursively()) {
            publish(current.copy(status = "Could not delete", source = null))
        } else {
            rows.update { list -> list.filterNot { it.dir == current.dir } }
            free.value = root.usableSpace
        }
    }

    private suspend fun transfer(item: OfflineEpisode, episodes: Episodes) {
        try {
            item.dir.mkdirs()
            item.store()
            queue.run {
                publish(item.copy(status = "Connecting"))
                val show = item.selection.show
                for ((file, url) in listOf("cover" to show.cover, "banner" to show.banner)) {
                    if (url?.startsWith("https://") != true || File(item.dir, file).isFile) continue
                    try {
                        val art = loadArt(url, if (file == "cover") 200 else 960) ?: continue
                        File(item.dir, file).outputStream().use { art.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                    } catch (_: IOException) { }
                }
                val ready = retryNetwork({ retry ->
                    if (root.usableSpace < RESERVE) throw IOException()
                    if (retry == 2) streams.remove(item.dir)
                    publish(latest(item).copy(status = "Reconnecting"))
                }) {
                    currentCoroutineContext().ensureActive()
                    val cached = streams[item.dir]
                    val sources = if (cached != null) listOf(cached) else episodes.resolve(item.selection, item.mode)
                    var result: OfflineEpisode? = null
                    for (video in sources) {
                        currentCoroutineContext().ensureActive()
                        if (root.usableSpace < RESERVE) throw IOException()
                        streams[item.dir] = video
                        try {
                            result = download(item, video)
                            break
                        } catch (error: IOException) {
                            // Keep completed spans. Retrying the same URL skips cached segments.
                            if (latest(item).bytes > 0) throw error
                            streams.remove(item.dir)
                        }
                    }
                    result ?: throw IOException()
                }
                currentCoroutineContext().ensureActive()
                ready.store()
                streams.remove(item.dir)
                publish(ready)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            streams.remove(item.dir)
            publish(latest(item).copy(status = if (root.usableSpace < RESERVE) "Low storage" else "Download failed"))
        }
    }

    private suspend fun download(item: OfflineEpisode, video: Source): OfflineEpisode {
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(video.headers)
        val keys = mutableListOf<StreamKey>()
        val tracks = video.menuTracks()
        val pick = item.pick
        if (!tracks.supports(pick)) throw IOException()
        if (tracks.quality.isNotEmpty()) {
            val index = tracks.quality[pick.quality] ?: tracks.quality.minBy { entry ->
                val height = entry.key.removeSuffix("p").toIntOrNull() ?: 0
                if (height in 1..720) 720 - height else 1000 + height
            }.value
            keys += StreamKey(0, 0, index)
            val audio = tracks.audio[pick.audio]
            (audio?.let { listOf(it) } ?: tracks.audio.values).forEach { keys += StreamKey(0, 1, it) }
            val subs = tracks.subtitles[pick.subtitle]
            if (subs != null) keys += StreamKey(0, 2, subs)
            else if (pick.subtitle.isEmpty()) tracks.subtitles.values.forEach { keys += StreamKey(0, 2, it) }
        }
        val selected = video.withCaptions(when {
            pick.subtitle.isEmpty() -> video.captions
            pick.subtitle in tracks.subtitles || pick.subtitle == "Off" -> emptyList()
            else -> listOfNotNull(tracks.captions[pick.subtitle])
        })
        val cache = SimpleCache(item.media, NoOpCacheEvictor())
        try {
            val factory = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(http)
            val media = selected.mediaItem().buildUpon().setStreamKeys(keys).build()
            val downloader: Downloader = if (video.hls) HlsDownloader(media, factory)
                else ProgressiveDownloader(media, factory)
            val job = currentCoroutineContext().job
            var last = 0L
            fun progress(percent: Int?) {
                job.ensureActive()
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - last < 450) return
                last = now
                if (root.usableSpace < RESERVE) throw IOException()
                publish(item.copy(status = "Downloading", bytes = cache.cacheSpace, percent = percent))
            }
            runInterruptible {
                downloader.download { _, _, pct -> progress(pct.takeIf { it >= 0 }?.toInt()) }
                for (caption in selected.captions) {
                    ProgressiveDownloader(MediaItem.fromUri(caption.url), factory)
                        .download { _, _, _ -> progress(null) }
                }
            }
            if (cache.cacheSpace <= 0) throw IOException()
            return item.copy(status = "Ready", bytes = cache.cacheSpace, source = selected, keys = keys)
        } finally {
            cache.release()
        }
    }
}
