package dev.anigui

import android.app.Application
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.*
import java.io.File
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject

class AniApplication : Application() {
    internal val downloads by lazy { Downloads(File(noBackupFilesDir, "downloads"), ::downloadNotice) }
    internal val library by lazy { Library(File(noBackupFilesDir, "library.preferences_pb")) }
}

internal data class CaptionStyle(val size: Int = 100, val bottom: Int = 8)

internal data class LibraryState(
    val shows: List<Show> = emptyList(),
    val recent: List<Show> = emptyList(),
    val record: Boolean = true,
    val downloadLimit: Int = 2,
    val dynamic: Boolean = false,
    val audio: AudioMode? = null,
    val positions: Map<String, Long> = emptyMap(),
    val durations: Map<String, Long> = emptyMap(),
    val watched: Set<String> = emptySet(),
    val lastEpisodes: Map<String, String> = emptyMap(),
    val lastPlayed: String? = null,
    val captionStyle: CaptionStyle = CaptionStyle()
) {
    fun lastEpisode(series: String): String? {
        lastEpisodes[series]?.let { return it }
        val prefix = "$series/"
        lastPlayed?.takeIf { it.startsWith(prefix) }?.let { return it.removePrefix(prefix) }
        // Older versions only recorded the global last play and unordered progress.
        return (positions.keys + watched).singleOrNull { it.startsWith(prefix) }?.removePrefix(prefix)
    }

    fun checkpoint(selection: Selection, ms: Long, duration: Long = 0L, ended: Boolean = false): LibraryState {
        if (!record) return this
        val key = "${selection.show.key}/${selection.number}"
        val partial = !ended && ms >= 1000
        return copy(
            lastEpisodes = if (partial || ended) lastEpisodes + (selection.show.key to selection.number) else lastEpisodes,
            lastPlayed = if (partial) key else lastPlayed?.takeUnless { it == key },
            watched = when { ended -> watched + key; partial -> watched - key; else -> watched },
            durations = when {
                !partial -> durations - key
                duration > 0 -> durations + (key to duration)
                else -> durations
            },
            positions = if (partial) positions + (key to ms) else positions - key
        )
    }

    fun opened(show: Show): LibraryState {
        if (!record) return this
        return copy(recent = (listOf(show) + recent.filterNot { it.key == show.key }).take(20))
    }

    fun toggle(show: Show): LibraryState {
        val remaining = shows.filterNot { it.key == show.key }
        return copy(shows = if (remaining.size == shows.size) listOf(show) + shows else remaining)
    }
}

private val favoritesKey = stringPreferencesKey("favorites")
private val historyKey = stringPreferencesKey("openedSeries")

private object RetireQueryHistory : DataMigration<Preferences> {
    private val terms = stringPreferencesKey("history")
    private val automatic = booleanPreferencesKey("automaticHistory")
    override suspend fun shouldMigrate(currentData: Preferences) =
        terms in currentData || automatic in currentData
    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.toMutablePreferences().apply {
            remove(terms)
            remove(automatic)
        }.toPreferences()
    override suspend fun cleanUp() = Unit
}

private val recordKey = booleanPreferencesKey("record")
private val captionSizeKey = intPreferencesKey("captionSize")
private val captionBottomKey = intPreferencesKey("captionBottom")
private val downloadLimitKey = intPreferencesKey("downloadLimit")
private val dynamicKey = booleanPreferencesKey("dynamic")
private val lastEpisodesKey = stringSetPreferencesKey("lastEpisodes")
private val lastPlayedKey = stringPreferencesKey("lastPlayed")
private val watchedKey = stringSetPreferencesKey("finishedEpisodes")
private val durationsKey = stringSetPreferencesKey("episodeDurations")
private val positionsKey = stringSetPreferencesKey("episodePositions")
private val audioKey = stringPreferencesKey("audio")

private fun encodeShows(shows: List<Show>): String {
    val rows = JSONArray()
    shows.forEach { show ->
        rows.put(JSONObject().put("key", show.key).put("id", show.aniListId)
            .put("title", show.title).put("format", show.format)
            .put("cover", show.cover).put("banner", show.banner)
            .put("year", show.year).put("count", show.episodeCount))
    }
    return rows.toString()
}

private fun decodeShows(value: String?): List<Show> {
    val rows = JSONArray(value ?: "[]")
    return List(rows.length()) {
        val row = rows.getJSONObject(it)
        Show(row.getString("key"), row.optInt("id").takeIf { it > 0 }, row.getString("title"),
            row.optString("format").ifBlank { null }, row.optInt("year").takeIf { it > 0 },
            row.optInt("count").takeIf { it > 0 },
            row.optString("cover").ifBlank { null }, row.optString("banner").ifBlank { null })
    }
}

private fun decode(prefs: Preferences): LibraryState {
    return LibraryState(
        shows = decodeShows(prefs[favoritesKey]),
        recent = decodeShows(prefs[historyKey]),
        record = prefs[recordKey] ?: true,
        captionStyle = CaptionStyle((prefs[captionSizeKey] ?: 100).coerceIn(50, 200),
            (prefs[captionBottomKey] ?: 8).coerceIn(0, 80)),
        downloadLimit = (prefs[downloadLimitKey] ?: 2).coerceIn(1, 10),
        dynamic = prefs[dynamicKey] ?: false,
        lastEpisodes = prefs[lastEpisodesKey].orEmpty().associate {
            it.substringBeforeLast('/') to it.substringAfterLast('/')
        },
        lastPlayed = prefs[lastPlayedKey],
        watched = prefs[watchedKey].orEmpty(),
        durations = prefs[durationsKey].orEmpty().associate {
            it.substringBeforeLast(':') to (it.substringAfterLast(':').toLongOrNull() ?: 0L)
        },
        positions = prefs[positionsKey].orEmpty().associate {
            it.substringBeforeLast(':') to (it.substringAfterLast(':').toLongOrNull() ?: 0L)
        },
        audio = AudioMode.entries.find { it.name == prefs[audioKey] }
    )
}

internal class Library(file: File? = null) {
    private val store = file?.let { PreferenceDataStoreFactory.create(migrations = listOf(RetireQueryHistory)) { it } }
    private val memory = MutableStateFlow(LibraryState())
    val data: Flow<LibraryState> = store?.data?.map(::decode) ?: memory

    suspend fun change(transform: (LibraryState) -> LibraryState) {
        if (store == null) return memory.update(transform)
        store.edit { prefs ->
            val before = decode(prefs)
            val after = transform(before)
            if (before.shows != after.shows) prefs[favoritesKey] = encodeShows(after.shows)
            if (before.recent != after.recent) prefs[historyKey] = encodeShows(after.recent)
            if (before.watched != after.watched) prefs[watchedKey] = after.watched
            if (before.durations != after.durations) {
                prefs[durationsKey] = after.durations.map { "${it.key}:${it.value}" }.toSet()
            }
            if (before.positions != after.positions) {
                prefs[positionsKey] = after.positions.map { (key, ms) -> "$key:$ms" }.toSet()
            }
            if (before.lastEpisodes != after.lastEpisodes) {
                prefs[lastEpisodesKey] = after.lastEpisodes.map { "${it.key}/${it.value}" }.toSet()
            }
            val last = after.lastPlayed
            if (last != null && last in after.positions) prefs[lastPlayedKey] = last else prefs.remove(lastPlayedKey)
            prefs[recordKey] = after.record
            prefs[downloadLimitKey] = after.downloadLimit.coerceIn(1, 10)
            prefs[dynamicKey] = after.dynamic
            prefs[captionSizeKey] = after.captionStyle.size
            prefs[captionBottomKey] = after.captionStyle.bottom
            if (after.audio == null) prefs.remove(audioKey) else prefs[audioKey] = after.audio.name
        }
    }
}
