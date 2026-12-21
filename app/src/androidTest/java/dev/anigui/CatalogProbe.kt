package dev.anigui

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class CatalogProbe : Instrumentation() {
    private var offline = false
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        offline = arguments?.getString("offline") == "true"
        if (arguments?.getString("live") == "true") start()
        else finish(Activity.RESULT_CANCELED, Bundle())
    }

    override fun onStart() {
        val result = Bundle()
        val success = runCatching {
            runBlocking {
                val api = Miruro()
                val shows = api.search("Frieren")
                result.putInt("shows", shows.size)
                val show = shows.single { it.aniListId == 154587 }
                check(show.title.contains("Frieren", ignoreCase = true))
                result.putBoolean("verifiedId", true)
                if (offline) {
                    val root = java.io.File(targetContext.cacheDir, "offline-check")
                    root.deleteRecursively()
                    try {
                        val episodes = Episodes(this, api::watch)
                        val selection = Selection(show, "1")
                        val menu = inspectTracks(episodes, selection, AudioMode.SUB)
                        val quality = menu.quality.keys.minByOrNull { it.removeSuffix("p").toIntOrNull() ?: Int.MAX_VALUE }.orEmpty()
                        val subtitle = (menu.subtitles.keys + menu.captions.keys).firstOrNull {
                            it.contains("English", true) && !it.contains("forced", true)
                        }.orEmpty()
                        result.putString("quality", quality)
                        result.putString("subtitle", subtitle)
                        val downloads = Downloads(root)
                        downloads.enqueue(selection, AudioMode.SUB, episodes, DownloadPick(quality, menu.audio.keys.firstOrNull().orEmpty(), subtitle))
                        val item = withTimeout(1200000) { downloads.items.first { it.firstOrNull()?.active == false }.first() }
                        result.putString("download", item.status)
                        check(item.source != null)
                        val restored = withTimeout(5000) { Downloads(root).items.first { it.isNotEmpty() }.first() }
                        result.putLong("bytes", restored.bytes)
                        check(restored.selection.show.title == show.title)
                        val playback = checkPlayer(checkNotNull(restored.source), restored)
                        result.putString("cacheOnly", playback)
                        check(playback == "framesDecoded")
                    } finally {
                        root.deleteRecursively()
                    }
                    return@runBlocking
                }
                val page = api.watch(Selection(show, "1"))
                val episodes = parseEpisodes(show, page)
                result.putInt("episodes", episodes.size)
                result.putBoolean("sub", "track:\"sub\"" in page || "track:\"ssub\"" in page)
                result.putBoolean("dub", "track:\"dub\"" in page)
                check(episodes.map { it.number }.containsAll((1..28).map { it.toString() }))
                val sources = parseSources(page)
                result.putInt("withHeaders", sources.count { it.headers.isNotEmpty() })
                val outcomes = AudioMode.entries.map { mode ->
                    result.putInt(mode.name, sources.count { it.mode == mode })
                    var attempt = 0
                    sources.tryPlayback(mode) { source ->
                        val outcome = checkPlayer(source)
                        result.putString(mode.name + attempt++, outcome)
                        outcome == "framesDecoded"
                    }
                }
                check(outcomes.all { it })
            }
        }.onFailure {
            result.putString("error", it.javaClass.simpleName)
            if (it is java.util.regex.PatternSyntaxException) result.putString("pattern", it.pattern)
            if (it is HttpFailure) result.putInt("http", it.status)
        }.isSuccess
        finish(if (success) Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
    }
}
