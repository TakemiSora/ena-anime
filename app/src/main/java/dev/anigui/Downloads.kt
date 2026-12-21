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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.*
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class OfflineEpisode(
    val dir: File, val selection: Selection, val mode: AudioMode,
    val status: String = "Queued", val bytes: Long = 0, val percent: Int? = null,
    val source: Source? = null, val keys: List<StreamKey> = emptyList()
) {
    val media get() = File(dir, "media")
    val active get() = status in listOf("Queued", "Connecting", "Downloading")
    fun matches(s: Selection, m: AudioMode) = selection.show.key == s.show.key &&
        selection.number == s.number && mode == m

    fun store() {
        val json = JSONObject().put("id", selection.show.key).put("title", selection.show.title)
            .put("number", selection.number).put("mode", mode.name)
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
    val selection = Selection(Show(json.getString("id"), null, json.getString("title")), json.getString("number"))
    val mode = AudioMode.valueOf(json.getString("mode"))
    val item = OfflineEpisode(dir, selection, mode, "Interrupted", dir.walk().filter { it.isFile }.sumOf { it.length() })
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

// Application lifetime, with one transfer at a time and separate caches for independent deletion.
internal class Downloads(private val root: File) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Semaphore(1)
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
        rows.update { list -> list.map { if (it.dir == item.dir) item else it } }
        free.value = root.usableSpace
    }

    @Synchronized
    fun enqueue(selection: Selection, mode: AudioMode, episodes: Episodes) {
        val item = OfflineEpisode(File(root, UUID.randomUUID().toString()), selection, mode)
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

    @Synchronized
    fun remove(item: OfflineEpisode, retry: Episodes? = null) {
        val previous = jobs[item.dir]
        previous?.cancel()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            previous?.join()
            if (!item.dir.deleteRecursively()) {
                publish(item.copy(status = "Could not delete", source = null))
                return@launch
            }
            rows.update { list -> list.filterNot { it.dir == item.dir } }
            free.value = root.usableSpace
            if (retry != null) enqueue(item.selection, item.mode, retry)
        }
        jobs[item.dir] = job
        job.invokeOnCompletion { synchronized(this) { jobs.remove(item.dir, job) } }
        job.start()
    }

    private suspend fun transfer(item: OfflineEpisode, episodes: Episodes) {
        try {
            item.dir.mkdirs()
            item.store()
            queue.withPermit {
                publish(item.copy(status = "Connecting"))
                for (video in episodes.resolve(item.selection, item.mode)) {
                    currentCoroutineContext().ensureActive()
                    if (root.usableSpace < RESERVE) break
                    try {
                        val ready = download(item, video)
                        currentCoroutineContext().ensureActive()
                        ready.store()
                        publish(ready)
                        return
                    } catch (_: IOException) {
                        if (!item.media.deleteRecursively()) break
                    }
                }
                throw IOException()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            item.media.deleteRecursively()
            publish(item.copy(status = if (root.usableSpace < RESERVE) "Low storage" else "Download failed"))
        }
    }

    private suspend fun download(item: OfflineEpisode, video: Source): OfflineEpisode {
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(video.headers)
        val keys = mutableListOf<StreamKey>()
        if (video.hls) {
            val playlist = ParsingLoadable.load(http.createDataSource(), HlsPlaylistParser(),
                Uri.parse(video.address), C.DATA_TYPE_MANIFEST)
            if (playlist is HlsMultivariantPlaylist) {
                val variants = playlist.variants
                val index = variants.indices.minByOrNull {
                    val height = variants[it].format.height
                    if (height in 1..720) 720 - height else 1000 + height
                } ?: throw IOException()
                keys += StreamKey(0, 0, index)
                playlist.audios.indices.forEach { keys += StreamKey(0, 1, it) }
                playlist.subtitles.indices.forEach { keys += StreamKey(0, 2, it) }
            }
        }
        val cache = SimpleCache(item.media, NoOpCacheEvictor())
        try {
            val factory = CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(http)
            val media = video.mediaItem().buildUpon().setStreamKeys(keys).build()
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
                for (caption in video.captions) {
                    ProgressiveDownloader(MediaItem.fromUri(caption.url), factory)
                        .download { _, _, _ -> progress(null) }
                }
            }
            if (cache.cacheSpace <= 0) throw IOException()
            return item.copy(status = "Ready", bytes = cache.cacheSpace, source = video, keys = keys)
        } finally {
            cache.release()
        }
    }
}
