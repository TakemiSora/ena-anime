package dev.anigui

import org.junit.Assert.*
import org.junit.Test

class PlaybackTest {
    @Test fun separatesModesAndServerHeaders() {
        val sources = parseSources(
            """tracks:[{track:"sub",servers:[{server:"A",streams:[{url:"https://a.example/playlist",format:"hls"}],headers:{Referer:"https://a.example/"}}]},{track:"dub",servers:[{server:"B",streams:[{url:"https://b.example/v.mp4"},{url:"file:///tmp/v"}],headers:{Origin:"bad"}}]}],config:{}"""
        )
        assertEquals(listOf(AudioMode.SUB, AudioMode.DUB), sources.map { it.mode })
        assertTrue(sources.first().hls)
        assertEquals("https://a.example/", sources.first().headers["Referer"])
        assertTrue(sources.last().headers.isEmpty())
        assertFalse(sources.last().hls)
    }

    @Test fun retryStaysInSelectedModeAndStopsAtSuccess() {
        val sources = listOf(AudioMode.SUB, AudioMode.DUB, AudioMode.SUB, AudioMode.SUB)
            .mapIndexed { i, mode -> Source(mode, "https://s$i.example/video", true, emptyMap()) }
        val tried = mutableListOf<Source>()
        assertTrue(sources.tryPlayback(AudioMode.SUB) {
            tried.add(it)
            it == sources[2]
        })
        assertEquals(listOf(sources[0], sources[2]), tried)
        assertFalse(sources.tryPlayback(AudioMode.DUB) { false })
    }
}
