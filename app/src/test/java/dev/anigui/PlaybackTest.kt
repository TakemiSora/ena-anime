package dev.anigui

import org.junit.Assert.*
import org.junit.Test

class PlaybackTest {
    @Test fun horizontalSeekClampsAndScalesToShortVideos() {
        assertEquals(90000L, swipeTarget(30000L, .5f, 180000L))
        assertEquals(0L, swipeTarget(30000L, -.5f, 180000L))
        assertEquals(15000L, swipeTarget(0L, .5f, 30000L))
        assertEquals(30000L, swipeTarget(29000L, .5f, 30000L))
    }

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

    @Test fun captionsStayWithTheirProvider() {
        val page = """c[0]={language:"fr",file:"https://b.example/fr.srt"};
            tracks:[{track:"ssub",providers:[
            {provider:"A",servers:[{server:"a",streams:[{url:"https://a.example/v"}]}],subtitles:[{language:"en",label:"English",file:"https://a.example/en.vtt"},{language:"bad",file:"file:///bad"}]},
            {provider:"B",servers:[{server:"b",streams:[{url:"https://b.example/v"}]}],subtitles:c}
            ]}],config:{}"""
        val sources = parseSources(page)
        assertEquals(2, sources.size)
        assertEquals("English", sources.first().captions.single().label)
        assertEquals("fr", sources.last().captions.single().language)
        assertEquals("application/x-subrip", sources.last().captions.single().mime)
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
