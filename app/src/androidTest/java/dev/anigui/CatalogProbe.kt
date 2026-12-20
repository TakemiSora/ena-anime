package dev.anigui

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import kotlinx.coroutines.runBlocking

class CatalogProbe : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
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
                val page = api.watch(Selection(show, "1"))
                val episodes = parseEpisodes(show, page)
                result.putInt("episodes", episodes.size)
                result.putBoolean("sub", "track:\"sub\"" in page || "track:\"ssub\"" in page)
                result.putBoolean("dub", "track:\"dub\"" in page)
                check(episodes.map { it.number }.containsAll((1..28).map { it.toString() }))
            }
        }.onFailure {
            result.putString("error", it.javaClass.simpleName)
            if (it is java.util.regex.PatternSyntaxException) result.putString("pattern", it.pattern)
            if (it is HttpFailure) result.putInt("http", it.status)
        }.isSuccess
        finish(if (success) Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
    }
}
