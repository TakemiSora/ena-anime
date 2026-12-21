package dev.anigui

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import java.net.URI
import org.json.JSONObject

enum class AudioMode { SUB, DUB }

internal data class Caption(val language: String, val label: String, val url: String, val mime: String)

class Source internal constructor(
    val mode: AudioMode,
    internal val address: String,
    val hls: Boolean,
    internal val headers: Map<String, String>,
    internal val captions: List<Caption> = emptyList()
) {
    internal fun withCaptions(value: List<Caption>) = Source(mode, address, hls, headers, value)

    fun mediaItem(): MediaItem = MediaItem.Builder().setUri(address).apply {
        setSubtitleConfigurations(captions.map { caption ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(caption.url))
                .setLanguage(caption.language).setLabel(caption.label)
                .setMimeType(caption.mime).build()
        })
        if (hls) setMimeType(MimeTypes.APPLICATION_M3U8)
    }.build()
}

internal fun captionMime(content: String, declared: String): String {
    val sample = content.trimStart('\uFEFF', ' ', '\r', '\n', '\t')
    return when {
        sample.startsWith("[Script Info]", ignoreCase = true) ||
            sample.startsWith("[V4+ Styles]", ignoreCase = true) -> MimeTypes.TEXT_SSA
        sample.startsWith("WEBVTT", ignoreCase = true) -> MimeTypes.TEXT_VTT
        sample.startsWith("<?xml", ignoreCase = true) || sample.startsWith("<tt", ignoreCase = true) ->
            MimeTypes.APPLICATION_TTML
        Regex("(?m)^\\d+\\s*\\r?\\n\\d{2}:\\d{2}:\\d{2}[,.]\\d{3}\\s*-->").containsMatchIn(sample) ->
            MimeTypes.APPLICATION_SUBRIP
        else -> declared
    }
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
        val providers = track.split("{provider:\"")
        providers.flatMap { provider ->
            val captions = readCaptions(provider, page)
            provider.split("{server:\"").drop(1).flatMap { server ->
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
                    Source(mode, address, "format:\"hls" in entry || uri.path.endsWith(".m3u8"), headers, captions)
                }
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

private fun readCaptions(provider: String, page: String): List<Caption> {
    val value = provider.substringAfter("subtitles:", "")
    val entries = when {
        value.startsWith("[") -> value.substringAfter('[').substringBefore(']').split("},{")
        else -> {
            val variable = value.takeWhile { it.isLetterOrDigit() }
            if (!variable.matches(Regex("[a-zA-Z][a-zA-Z0-9]{0,7}"))) return emptyList()
            Regex("""\b$variable\[\d+\]=\{language:[^}]+""")
                .findAll(page.substringBefore("tracks:[")).map { it.value }.toList()
        }
    }
    return entries.mapNotNull { entry ->
        fun field(name: String): String? {
            val raw = entry.substringAfter("$name:\"", "").substringBefore('"')
            if (raw.isBlank()) return null
            return runCatching { JSONObject("{\"v\":\"$raw\"}").getString("v") }.getOrNull()
        }
        val url = field("file") ?: return@mapNotNull null
        val uri = runCatching { URI(url) }.getOrNull() ?: return@mapNotNull null
        if (uri.scheme != "https" || uri.host == null || uri.userInfo != null) return@mapNotNull null
        val lang = field("language") ?: "und"
        val label = field("label") ?: lang
        val mime = when (uri.path.substringAfterLast('.').lowercase()) {
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "ttml" -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.TEXT_VTT
        }
        val code = if (lang.equals("english", true) || lang == "eng") "en" else lang
        Caption(code, label, url, mime)
    }.distinctBy { it.url }
}
