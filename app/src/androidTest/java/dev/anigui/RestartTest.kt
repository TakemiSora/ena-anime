package dev.anigui

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class RestartTest {
    @Test fun roundTrip() = runBlocking {
        val action = InstrumentationRegistry.getArguments().getString("libraryTest")
        assumeTrue(action == "write" || action == "read")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.noBackupFilesDir, "restart-test.preferences_pb")
        val store = Library(file)
        val expected = LibraryState(
            shows = listOf(Show("abc", 123, "海の \"Test\"", "TV", 2024, 12), Show("def", null, "Other")),
            recent = listOf(Show("history", 12, "テスト", "TV", 2025, 24)), record = false, dynamic = true, audio = AudioMode.DUB
        )
        if (action == "write") {
            store.change { expected }
            assertEquals(expected, store.data.first())
        } else {
            assertEquals(expected, store.data.first())
            store.change { LibraryState() }
            assertEquals(LibraryState(), store.data.first())
        }
    }
}
