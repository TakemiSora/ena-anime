package dev.anigui

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class CatalogTest {
    @Test fun preservesQueryAndSelection() = runBlocking {
        val term = "魔法 \"test\" & ?"
        val catalog = AniListCatalog { body ->
            val vars = JSONObject(body).getJSONObject("variables")
            if (vars.has("q")) {
                assertEquals(term, vars.getString("q"))
                """{"data":{"Page":{"media":[{"id":9,"title":{"romaji":"A"}},{"id":2,"title":{"romaji":"A"}}]}}}"""
            } else {
                assertEquals(2, vars.getInt("id"))
                """{"data":{"Media":{"streamingEpisodes":[{"title":"Episode 1.5","url":null},{"title":"Special"}]}}}"""
            }
        }
        val episodes = catalog.episodes(catalog.search(term).last())
        assertEquals(listOf("Episode 1.5", "Special"), episodes.map { it.title })
        assertNull(episodes.first().link)
    }

    @Test fun emptyResults() = runBlocking {
        assertTrue(AniListCatalog { """{"data":{"Page":{"media":[]}}}""" }.search("none").isEmpty())
    }

    @Test(expected = IOException::class) fun providerError() {
        runBlocking { AniListCatalog { """{"errors":[{}]}""" }.search("test") }
    }

    @Test fun liveMetadata() = runBlocking {
        org.junit.Assume.assumeTrue(System.getenv("ANI_LIVE_TEST") == "1")
        val catalog = AniListCatalog()
        val series = catalog.search("Frieren").single { it.id == 154587 }
        assertTrue(catalog.episodes(series).any { it.title.startsWith("Episode 1 ") })
    }
}
