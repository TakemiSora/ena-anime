package dev.anigui

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.After

@OptIn(ExperimentalCoroutinesApi::class)
class SearchModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun staleResponseAndClear() = runTest(dispatcher) {
        val show = Show("new", 2, "New")
        val model = SearchModel(SavedStateHandle()) {
            if (it == "old") withContext(NonCancellable) { delay(150); emptyList() }
            else listOf(show)
        }
        model.submit("old")
        runCurrent()
        model.submit("new")
        advanceUntilIdle()
        assertEquals(Results.Ready(listOf(show)), model.state.value.results)
        model.submit("old")
        runCurrent()
        model.edit("")
        advanceUntilIdle()
        assertEquals(SearchState(""), model.state.value)
    }

    @Test fun submitRetryAndRestore() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        var calls = 0
        val model = SearchModel(handle) {
            if (++calls == 1) throw HttpFailure(403)
            emptyList()
        }
        model.edit("   Test  ")
        assertEquals(0, calls)
        model.submit()
        model.submit()
        advanceUntilIdle()
        assertEquals(1, calls)
        assertTrue(model.state.value.results is Results.Failed)
        model.submit()
        advanceUntilIdle()
        assertEquals(SearchState("Test", Results.Ready(emptyList())), model.state.value)
        val restored = SearchModel(handle) { listOf(Show("k", null, it)) }
        advanceUntilIdle()
        assertEquals("Test", restored.state.value.query)
        assertTrue(restored.state.value.results is Results.Ready)
    }

    @Test fun waitsForLastEditAndPreservesSpaces() = runTest(dispatcher) {
        val calls = mutableListOf<String>()
        val model = SearchModel(SavedStateHandle()) { calls.add(it); emptyList() }
        for (text in listOf("F", "Fr", "Fri", "Frieren ")) {
            model.edit(text)
            advanceTimeBy(120)
        }
        advanceTimeBy(379)
        runCurrent()
        assertTrue(calls.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("Frieren"), calls)
        assertEquals("Frieren ", model.state.value.query)
        model.submit()
        model.edit("Frieren")
        advanceUntilIdle()
        assertEquals(1, calls.size)
    }

    @Test fun clearCancelsTimerAndSubmitSkipsDelay() = runTest(dispatcher) {
        val calls = mutableListOf<String>()
        val model = SearchModel(SavedStateHandle()) { calls.add(it); emptyList() }
        model.edit("never")
        advanceTimeBy(499)
        model.edit("")
        model.edit("  ")
        advanceUntilIdle()
        assertTrue(calls.isEmpty())
        model.edit("now")
        model.submit()
        runCurrent()
        assertEquals(listOf("now"), calls)
        advanceUntilIdle()
        assertEquals(1, calls.size)
    }

    @Test fun providerMetadata() = runBlocking {
        val show = Miruro {
            """items:[{id:"test",external_ids:{anilist:["123"]},title:{romaji:"Name"},format:"TV",year:2023,episodes:28}],entityItems:[]"""
        }.search("Name").single()
        assertEquals("TV  ·  2023  ·  28 episodes", show.metadata)
    }
}
