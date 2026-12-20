package dev.anigui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UpstreamFormatTest {
    @Test fun duplicateTitles() = runBlocking {
        val item = """external_ids:{anilist:["1"]},title:{romaji:"A"},format:"TV"}"""
        val catalog = Miruro { """items:[{id:"x",$item,{id:"y",$item],entityItems:[]""" }
        val shows = catalog.search("A")
        assertEquals(listOf("x", "y"), shows.map { it.key })
        assertTrue(Miruro { "items:[],entityItems:[]" }.search("none").isEmpty())
    }

    @Test fun blockedPageAndRetry() = runBlocking {
        var attempts = 0
        val catalog = Miruro {
            if (attempts++ == 0) "<title>Attention Required!</title>" else "items:[],entityItems:[]"
        }
        assertTrue(runCatching { catalog.search("A") }.exceptionOrNull() is PageChanged)
        assertTrue(catalog.search("A").isEmpty())
    }

    @Test fun fractionalLabels() = runBlocking {
        val show = Show("id", null, "A")
        val catalog = Miruro { "{number:2},{number:1.5};a.number=1.5" }
        assertEquals(listOf("1.5", "2"), catalog.episodes(show).map { it.number })
    }
}
