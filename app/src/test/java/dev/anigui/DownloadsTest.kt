package dev.anigui

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import java.io.IOException
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun transientFailuresBackOffAndRecover() = runTest {
        var calls = 0
        val retries = mutableListOf<Int>()
        val result = retryNetwork({ retries.add(it) }) {
            if (++calls < 3) throw IOException()
            "done"
        }
        assertEquals("done", result)
        assertEquals(listOf(0, 1), retries)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun limitAndCancellationReleaseSlots() = runTest {
        val slots = TransferSlots()
        var active = 0
        val jobs = List(12) { launch {
            slots.run {
                active++
                try { awaitCancellation() } finally { active-- }
            }
        } }
        runCurrent()
        assertEquals(2, active)
        slots.limit(12)
        runCurrent()
        assertEquals(10, active)
        jobs.first().cancelAndJoin()
        runCurrent()
        assertEquals(10, active)
        slots.limit(1)
        jobs.drop(1).take(10).forEach { it.cancelAndJoin() }
        runCurrent()
        assertEquals(1, active)
        jobs.last().cancelAndJoin()
    }

    @Test fun pauseAndResumeKeepsPartialFiles() = runBlocking {
        val selection = Selection(Show("a", 1, "Test"), "4")
        val entries = kotlinx.coroutines.channels.Channel<Unit>(2)
        val episodes = Episodes(this, { entries.send(Unit); awaitCancellation() })
        val library = Downloads(temp.root)
        withTimeout(5000) {
            library.enqueue(selection, AudioMode.SUB, episodes)
            entries.receive()
            val item = library.items.value.single()
            item.media.mkdirs()
            val part = File(item.media, "partial")
            part.writeText("cached data")
            library.pause(item)
            val paused = library.items.first { it.single().status == "Paused" }.single()
            library.resume(paused, episodes)
            entries.receive()
            assertEquals("cached data", part.readText())
            library.remove(item)
            library.items.first { it.isEmpty() }
            assertFalse(item.dir.exists())
        }
        Unit
    }

    @Test fun restoreOfflineAndRemoveOnlySelectedEpisode() = runBlocking {
        val selection = Selection(Show("key", 8, "A show", "TV", 2026, 12, "cover", "banner"), "2.5")
        val caption = Caption("en", "English", "https://example.org/en", "text/vtt")
        val video = Source(AudioMode.SUB, "https://example.org/video", false, emptyMap(), listOf(caption))
        val pick = DownloadPick("720p", "Japanese", "English")
        val ready = OfflineEpisode(temp.newFolder("ready"), selection, AudioMode.SUB, source = video, pick = pick)
        ready.media.mkdirs()
        File(ready.media, "data").writeBytes(ByteArray(256))
        ready.store()
        val pending = OfflineEpisode(temp.newFolder("pending"), selection, AudioMode.DUB)
        pending.store()
        val library = Downloads(temp.root)
        val items = withTimeout(5000) { library.items.first { it.size == 2 } }
        val restored = items.single { it.matches(selection, AudioMode.SUB) }
        assertEquals(selection, restored.selection)
        assertEquals(pick, restored.pick)
        assertEquals(video.address, restored.source?.address)
        assertEquals(restored, items.localCopy(selection, AudioMode.SUB))
        assertNull(items.localCopy(selection, AudioMode.DUB))
        assertTrue(restored.copy(pick = pick.copy(subtitle = "Off")).trackSummary().contains("Subtitles: Off"))
        assertEquals(listOf(caption), restored.source?.captions)
        assertTrue(restored.bytes >= 256)
        assertNull(items.single { it.mode == AudioMode.DUB }.source)
        library.remove(restored)
        withTimeout(5000) { library.items.first { it.size == 1 } }
        assertFalse(ready.dir.exists())
        assertTrue(pending.dir.exists())
    }
}
