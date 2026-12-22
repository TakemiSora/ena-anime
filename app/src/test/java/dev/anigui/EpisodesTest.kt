package dev.anigui

import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EpisodesTest {
    private val show = Show("id", 1, "Test")
    private val page = """{number:1},{number:1.5},{number:2},tracks:[{track:"sub",servers:[{server:"a",streams:[{url:"https://a.example/1"}]}]}],config:{}"""
    private val dub = page.replace("sub", "dub")

    @Test fun resumeLoadsSavedSpecialDirectly() = runTest {
        val requests = mutableListOf<String>()
        val episodes = Episodes(this, {
            requests.add(it.number)
            page
        }, StandardTestDispatcher(testScheduler))
        episodes.open(show, startAt = "1.5")
        advanceUntilIdle()
        assertEquals(listOf("1.5"), requests)
        assertEquals("1.5", episodes.state.value?.number)
        assertEquals("2", episodes.state.value?.nextNumber)
    }

    @Test fun lateResponseCannotOverwriteCurrentOrClosedSeries() = runTest {
        val episodes = Episodes(this, {
            if (it.number == "1.5") withContext(NonCancellable) { delay(100); dub }
            else page
        }, StandardTestDispatcher(testScheduler))
        episodes.open(show)
        advanceUntilIdle()
        episodes.choose("1.5")
        runCurrent()
        episodes.choose("2")
        advanceUntilIdle()
        assertEquals("2", episodes.state.value?.number)
        assertEquals(setOf(AudioMode.SUB), episodes.state.value?.modes)
        episodes.choose("1.5")
        runCurrent()
        episodes.open(null)
        advanceUntilIdle()
        assertNull(episodes.state.value)
    }

    @Test fun failedLookupKeepsNumberAndRetryDoesNotSwitchLanguage() = runTest {
        val requests = mutableListOf<String>()
        val episodes = Episodes(this, {
            requests.add(it.number)
            when (requests.size) {
                1 -> dub
                2 -> throw IOException()
                else -> page
            }
        }, StandardTestDispatcher(testScheduler))
        episodes.open(show)
        advanceUntilIdle()
        episodes.choose("99")
        episodes.choose("1.5")
        advanceUntilIdle()
        assertNotNull(episodes.state.value?.error)
        assertTrue(episodes.state.value!!.modes.isEmpty())
        episodes.retry()
        advanceUntilIdle()
        assertEquals(listOf("1", "1.5", "1.5"), requests)
        assertEquals("1.5", episodes.state.value?.number)
        assertNull(episodes.state.value?.selectedMode)
        episodes.language(AudioMode.SUB)
        assertEquals(AudioMode.SUB, episodes.state.value?.selectedMode)
    }

    @Test fun downloadedModeWinsWhenOnlineAndWhenUnavailable() = runTest {
        val copy = OfflineEpisode(java.io.File("test"), Selection(show, "2"), AudioMode.DUB,
            source = Source(AudioMode.DUB, "https://example.org/copy", false, emptyMap()))
        var connected = true
        val episodes = Episodes(this, { if (connected) page else throw IOException() },
            StandardTestDispatcher(testScheduler), downloads = { listOf(copy) })
        for (online in listOf(true, false)) {
            connected = online
            episodes.open(show, AudioMode.SUB, "2")
            advanceUntilIdle()
            assertEquals(AudioMode.DUB, episodes.state.value?.selectedMode)
            assertNull(episodes.state.value?.error)
        }
    }

    @Test fun malformedListCanRecover() = runTest {
        var calls = 0
        val episodes = Episodes(this, { if (++calls == 1) "invalid" else page },
            StandardTestDispatcher(testScheduler))
        episodes.open(show)
        advanceUntilIdle()
        assertNotNull(episodes.state.value?.error)
        episodes.retry()
        advanceUntilIdle()
        assertEquals(listOf("1", "1.5", "2"), episodes.state.value?.numbers)
        assertEquals(AudioMode.SUB, episodes.state.value?.selectedMode)
    }
}
