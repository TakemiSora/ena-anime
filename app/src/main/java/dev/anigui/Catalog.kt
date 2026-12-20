package dev.anigui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Series(val id: Int, val title: String)
data class Episode(val title: String, val link: String?)

interface Catalog {
    suspend fun search(query: String): List<Series>
    suspend fun episodes(series: Series): List<Episode>
}

class AniListCatalog(private val request: (String) -> String = ::post) : Catalog {
    private fun data(query: String, variables: JSONObject): JSONObject {
        val body = JSONObject().put("query", query).put("variables", variables)
        val result = JSONObject(request(body.toString()))
        if (result.has("errors")) throw IOException("Catalog request failed")
        return result.getJSONObject("data")
    }

    override suspend fun search(query: String) = withContext(Dispatchers.IO) {
        require(query.isNotBlank())
        val page = data(
            "query(\$q:String!){Page(perPage:20){media(search:\$q,type:ANIME,isAdult:false){id title{romaji}}}}",
            JSONObject().put("q", query.trim())
        ).getJSONObject("Page").getJSONArray("media")
        List(page.length()) {
            val item = page.getJSONObject(it)
            Series(item.getInt("id"), item.getJSONObject("title").getString("romaji"))
        }
    }

    override suspend fun episodes(series: Series) = withContext(Dispatchers.IO) {
        val items = data(
            "query(\$id:Int!){Media(id:\$id,type:ANIME,isAdult:false){streamingEpisodes{title url}}}",
            JSONObject().put("id", series.id)
        ).getJSONObject("Media").getJSONArray("streamingEpisodes")
        List(items.length()) {
            val item = items.getJSONObject(it)
            Episode(item.getString("title"), item.optString("url").takeIf { url -> url.startsWith("https://") })
        }
    }
}

private fun post(body: String): String {
    val connection = URL("https://graphql.anilist.co").openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.instanceFollowRedirects = false
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(body.toByteArray()) }
        if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}
