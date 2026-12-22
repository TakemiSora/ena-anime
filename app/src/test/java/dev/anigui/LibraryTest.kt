package dev.anigui

import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    @Test fun lastEpisodeIsPerSeriesAndTracksRevisits() {
        val a = Show("a", null, "First")
        val b = Show("b", null, "Second")
        val history = LibraryState().checkpoint(Selection(a, "7"), 9000)
            .checkpoint(Selection(a, "1.5"), 5000)
            .checkpoint(Selection(b, "2"), 10000, 10000, ended = true)
        assertEquals("1.5", history.lastEpisode("a"))
        assertEquals("2", history.lastEpisode("b"))
        assertNull(history.lastEpisode("c"))
        assertNull(history.copy(lastEpisodes = emptyMap(), lastPlayed = null).lastEpisode("a"))
    }

    @Test fun progressCompletionAndReplay() {
        val episode = Selection(Show("a", null, "Title"), "4")
        val partial = LibraryState().checkpoint(episode, 5000, 20000)
        assertEquals(20000L, partial.durations["a/4"])
        val done = partial.checkpoint(episode, 20000, 20000, ended = true)
        assertTrue("a/4" in done.watched)
        assertTrue(done.positions.isEmpty())
        assertNull(done.lastPlayed)
        assertTrue(done.checkpoint(episode, 3000, 20000).watched.isEmpty())
    }

    @Test fun episodeProgressAndSpecials() {
        val show = Show("a", null, "Title")
        val first = Selection(show, "1")
        val special = Selection(show, "1.5")
        val saved = LibraryState().checkpoint(first, 5000).checkpoint(special, 8000)
        assertEquals(mapOf("a/1" to 5000L, "a/1.5" to 8000L), saved.positions)
        assertEquals("a/1.5", saved.lastPlayed)
        assertNull(saved.checkpoint(special, 0).lastPlayed)
        assertEquals("a/1.5", saved.checkpoint(first, 0).lastPlayed)
        assertEquals(saved.positions, saved.copy(record = false).checkpoint(first, 9000).positions)
        assertEquals(mapOf("a/1.5" to 8000L), saved.checkpoint(first, 0).positions)
        val episode = EpisodeState(show, listOf("1", "1.5", "3"), "1")
        assertEquals("1.5", episode.nextNumber)
        assertEquals("3", episode.copy(number = "1.5").nextNumber)
        assertNull(episode.copy(number = "3").nextNumber)
    }

    @Test fun historyBoundDeduplicationAndPause() {
        val full = (1..25).fold(LibraryState()) { state, n -> state.opened(Show("$n", null, "Title $n")) }
        assertEquals(20, full.recent.size)
        assertEquals("6", full.recent.last().key)
        val moved = full.opened(Show("9", null, "Updated"))
        assertEquals("Updated", moved.recent.first().title)
        assertEquals(20, moved.recent.size)
        assertEquals(1, moved.recent.count { it.key == "9" })
        assertEquals(moved.recent, moved.copy(record = false).opened(Show("x", null, "Private")).recent)
    }

    @Test fun sameTitleDifferentIds() {
        val a = Show("a", null, "Same")
        val b = a.copy(key = "b")
        assertEquals(listOf(b, a), LibraryState().opened(a).opened(b).recent)
        val saved = LibraryState().toggle(a).toggle(b)
        assertEquals(listOf(b, a), saved.shows)
        assertEquals(listOf(b), saved.toggle(a.copy(title = "Updated")).shows)
    }
}
