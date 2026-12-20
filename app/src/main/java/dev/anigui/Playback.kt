package dev.anigui

import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import java.net.URI
import org.json.JSONObject

enum class AudioMode { SUB, DUB }

class Source internal constructor(
    val mode: AudioMode,
    internal val address: String,
    val hls: Boolean,
    internal val headers: Map<String, String>
) {
    fun mediaItem(): MediaItem = MediaItem.Builder().setUri(address).apply {
        if (hls) setMimeType(MimeTypes.APPLICATION_M3U8)
    }.build()
}

suspend fun Miruro.sources(selection: Selection) = parseSources(watch(selection))

internal fun parseSources(page: String): List<Source> {
    val tracks = page.substringAfterLast("tracks:[", "").substringBefore("],config:", "")
    if (tracks.isBlank()) throw PageChanged()
    return tracks.split("{track:\"").drop(1).flatMap { track ->
        val mode = when (track.substringBefore('"')) {
            "ssub", "sub" -> AudioMode.SUB
            "dub" -> AudioMode.DUB
            else -> return@flatMap emptyList()
        }
        track.split("{server:\"").drop(1).flatMap { server ->
            val headers = buildMap {
                for (name in listOf("Referer", "Origin")) {
                    val value = server.substringAfter("$name:\"", "").substringBefore('"')
                    val uri = runCatching { URI(value) }.getOrNull() ?: continue
                    if (uri.scheme == "https" && uri.host != null && uri.userInfo == null &&
                        uri.rawQuery == null && uri.fragment == null && value.all { it.code in 33..126 }
                    ) put(name, value)
                }
            }
            val group = server.substringAfter("streams:[", "")
            group.substringBefore(']').split("{url:\"").drop(1).mapNotNull { entry ->
                val value = entry.substringBefore('"')
                val address = runCatching {
                    JSONObject("{\"url\":\"$value\"}").getString("url")
                }.getOrNull() ?: return@mapNotNull null
                val uri = runCatching { URI(address) }.getOrNull() ?: return@mapNotNull null
                if (uri.scheme != "https" || uri.host == null || uri.userInfo != null) return@mapNotNull null
                Source(mode, address, "format:\"hls" in entry || uri.path.endsWith(".m3u8"), headers)
            }
        }
    }.distinctBy { it.mode to it.address }
}

// Try different hosts first and never change language implicitly.
internal fun List<Source>.candidates(mode: AudioMode): List<Source> {
    val matching = filter { it.mode == mode }
    val hosts = matching.distinctBy { URI(it.address).host }
    return (hosts + matching).distinct().take(4)
}


internal fun List<Source>.tryPlayback(mode: AudioMode, attempt: (Source) -> Boolean): Boolean =
    candidates(mode).any(attempt)
