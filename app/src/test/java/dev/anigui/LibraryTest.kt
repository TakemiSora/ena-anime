package dev.anigui

import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    @Test fun historyBoundDeduplicationAndPause() {
        val full = (1..25).fold(LibraryState()) { state, n -> state.rememberQuery("Title $n") }
        assertEquals(20, full.recent.size)
        assertEquals("Title 6", full.recent.last())
        val moved = full.rememberQuery(" title 9 ")
        assertEquals("title 9", moved.recent.first())
        assertEquals(20, moved.recent.size)
        assertFalse("Title 9" in moved.recent)
        assertEquals(moved.recent, moved.copy(record = false).rememberQuery("private").recent)
    }

    @Test fun sameTitleDifferentIds() {
        val a = Show("a", null, "Same")
        val b = a.copy(key = "b")
        val saved = LibraryState().toggle(a).toggle(b)
        assertEquals(listOf(b, a), saved.shows)
        assertEquals(listOf(b), saved.toggle(a.copy(title = "Updated")).shows)
    }
}
