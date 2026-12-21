package dev.anigui

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadsTest {
    @get:Rule val temp = TemporaryFolder()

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
        assertEquals(listOf(caption), restored.source?.captions)
        assertTrue(restored.bytes >= 256)
        assertNull(items.single { it.mode == AudioMode.DUB }.source)
        library.remove(restored)
        withTimeout(5000) { library.items.first { it.size == 1 } }
        assertFalse(ready.dir.exists())
        assertTrue(pending.dir.exists())
    }
}
