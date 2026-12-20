package dev.anigui

import android.app.Application
import androidx.datastore.preferences.core.*
import java.io.File
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject

class AniApplication : Application() {
    internal val library by lazy { Library(File(noBackupFilesDir, "library.preferences_pb")) }
}

internal data class LibraryState(
    val shows: List<Show> = emptyList(),
    val recent: List<String> = emptyList(),
    val record: Boolean = true,
    val automatic: Boolean = false,
    val dynamic: Boolean = false,
    val audio: AudioMode? = null
) {
    fun rememberQuery(text: String): LibraryState {
        val query = text.trim()
        if (!record || query.isBlank()) return this
        return copy(recent = (listOf(query) + recent.filterNot { it.equals(query, true) }).take(20))
    }

    fun toggle(show: Show): LibraryState {
        val remaining = shows.filterNot { it.key == show.key }
        return copy(shows = if (remaining.size == shows.size) listOf(show) + shows else remaining)
    }
}

private val favoritesKey = stringPreferencesKey("favorites")
private val historyKey = stringPreferencesKey("history")
private val automaticKey = booleanPreferencesKey("automaticHistory")
private val recordKey = booleanPreferencesKey("record")
private val dynamicKey = booleanPreferencesKey("dynamic")
private val audioKey = stringPreferencesKey("audio")

private fun decode(prefs: Preferences): LibraryState {
    val shows = JSONArray(prefs[favoritesKey] ?: "[]")
    val history = JSONArray(prefs[historyKey] ?: "[]")
    return LibraryState(
        shows = List(shows.length()) {
            val row = shows.getJSONObject(it)
            Show(row.getString("key"), row.optInt("id").takeIf { it > 0 }, row.getString("title"),
                row.optString("format").ifBlank { null }, row.optInt("year").takeIf { it > 0 },
                row.optInt("count").takeIf { it > 0 })
        },
        recent = List(history.length()) { history.getString(it) },
        automatic = prefs[automaticKey] ?: false,
        record = prefs[recordKey] ?: true,
        dynamic = prefs[dynamicKey] ?: false,
        audio = AudioMode.entries.find { it.name == prefs[audioKey] }
    )
}

internal class Library(file: File? = null) {
    private val store = file?.let { PreferenceDataStoreFactory.create { it } }
    private val memory = MutableStateFlow(LibraryState())
    val data: Flow<LibraryState> = store?.data?.map(::decode) ?: memory

    suspend fun change(transform: (LibraryState) -> LibraryState) {
        if (store == null) return memory.update(transform)
        store.edit { prefs ->
            val before = decode(prefs)
            val after = transform(before)
            if (before.shows != after.shows) {
                val rows = JSONArray()
                after.shows.forEach { show ->
                    rows.put(JSONObject().put("key", show.key).put("id", show.aniListId)
                        .put("title", show.title).put("format", show.format)
                        .put("year", show.year).put("count", show.episodeCount))
                }
                prefs[favoritesKey] = rows.toString()
            }
            if (before.recent != after.recent) prefs[historyKey] = JSONArray(after.recent).toString()
            prefs[automaticKey] = after.automatic
            prefs[recordKey] = after.record
            prefs[dynamicKey] = after.dynamic
            if (after.audio == null) prefs.remove(audioKey) else prefs[audioKey] = after.audio.name
        }
    }
}
