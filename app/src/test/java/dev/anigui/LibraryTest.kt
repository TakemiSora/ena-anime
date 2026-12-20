package dev.anigui

import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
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
