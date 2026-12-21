package dev.anigui

import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Show(
    val key: String,
    val aniListId: Int?,
    val title: String,
    val format: String? = null,
    val year: Int? = null,
    val episodeCount: Int? = null,
    val cover: String? = null,
    val banner: String? = null
) {
    val metadata: String get() = listOfNotNull(
        format, year?.toString(), episodeCount?.let { if (it == 1) "1 episode" else "$it episodes" }
    ).joinToString("  ·  ")
}
data class Selection(val show: Show, val number: String)
class PageChanged : IOException("Unrecognized catalog response")
class HttpFailure(val status: Int) : IOException("HTTP $status")

class Miruro(private val fetch: (String) -> String = ::fetchPage) {
    suspend fun search(query: String): List<Show> = withContext(Dispatchers.IO) {
        require(query.isNotBlank())
        val page = fetch("/search?q=" + URLEncoder.encode(query.trim(), "UTF-8"))
        val raw = page.substringAfterLast("items:[", "").substringBefore("],entityItems:", "!")
        if (raw.isBlank()) return@withContext emptyList()
        parseShows(raw)
    }

    suspend fun airing(): List<Show> = withContext(Dispatchers.IO) {
        val raw = fetch("/").substringAfterLast("airing:[", "").substringBefore("],upcoming:")
        val shows = parseShows(raw, airing = true)
        val featured = shows.filter { it.banner != null }.shuffled().take(4)
        featured + shows.filterNot { it in featured }
    }

    private fun parseShows(raw: String, airing: Boolean = false): List<Show> {
        val shows = raw.removePrefix("{id:").split("},{id:").map { "{id:$it" }.mapNotNull { item ->
            if (airing && ("is_adult:false" !in item || "status:\"RELEASING\"" !in item)) return@mapNotNull null
            val key = Regex("""^\{id:"([A-Za-z0-9_-]+)"""").find(item)?.groupValues?.get(1)
                ?: return@mapNotNull null
            val id = Regex("""anilist:\["(\d+)"\]""").find(item)?.groupValues?.get(1)?.toIntOrNull()
            val titles = item.substringAfter("title:{", "").substringBefore("},format:")
            val title = listOf("english", "romaji").firstNotNullOfOrNull { field ->
                val value = Regex("""(?:^|,)$field:("(?:[^"\\]++|\\.)*")""")
                    .find(titles)?.groupValues?.get(1) ?: return@firstNotNullOfOrNull null
                runCatching { JSONObject("{\"v\":$value}").getString("v") }
                    .getOrNull()?.takeIf { it.isNotBlank() }
            } ?: return@mapNotNull null
            val format = Regex(""",format:"([a-zA-Z0-9_ -]+)"""").find(item)
                ?.groupValues?.get(1)?.replace('_', ' ')
            val year = Regex("""(?:season_year|seasonYear|year):"?(\d{4})""").find(item)
                ?.groupValues?.get(1)?.toIntOrNull()
            val count = Regex("""(?:episodes|episode_count|total_episodes):"?(\d+)""").find(item)
                ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
            fun image(name: String): String? {
                val url = item.substringAfter(",$name:\"", "").substringBefore('"')
                return url.takeIf { it.startsWith("https://") && it.length <= 2048 }
            }
            Show(key, id, title, format, year, count, image("cover_url"),
                image("banner_url") ?: image("background_url"))
        }
        if (shows.isEmpty()) throw PageChanged()
        return shows.distinctBy { it.key }
    }

    internal suspend fun watch(selection: Selection): String = withContext(Dispatchers.IO) {
        require(selection.show.key.matches(Regex("[A-Za-z0-9_-]+")))
        require(selection.number.matches(Regex("""\d+(?:\.\d+)?""")))
        fetch("/watch/${selection.show.key}/x?ep=${selection.number}")
    }

    suspend fun episodes(show: Show): List<Selection> = parseEpisodes(show, watch(Selection(show, "1")))
}

internal fun parseEpisodes(show: Show, page: String): List<Selection> {
    val numbers = Regex("""(?:[,{;]number:|\.number=)(\d+(?:\.\d+)?)""")
        .findAll(page).map { it.groupValues[1] }.distinct().sortedBy { it.toBigDecimal() }.toList()
    if (numbers.isEmpty()) throw PageChanged()
    return numbers.map { Selection(show, it) }
}

private fun fetchPage(path: String): String {
    val http = URL("https://miruro.cx$path").openConnection() as HttpsURLConnection
    try {
        http.connectTimeout = 10000
        http.readTimeout = 15000
        http.useCaches = false
        val status = http.responseCode
        if (status != 200) throw HttpFailure(status)
        return http.inputStream.bufferedReader().use { reader ->
            val buffer = CharArray(8192)
            buildString {
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    if (length + count > 4194304) throw IOException("Catalog response too large")
                    append(buffer, 0, count)
                }
            }
        }
    } finally {
        http.disconnect()
    }
}
