package dev.anigui

import androidx.compose.foundation.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.media3.common.*
import java.util.Locale
import kotlin.math.roundToInt

private class Choice(val label: String, val group: Tracks.Group, val index: Int)

private fun Tracks.choices(type: Int): List<Choice> {
    val options = groups.filter { it.type == type }.flatMap { group ->
        (0 until group.length).mapNotNull { i ->
            if (!group.isTrackSupported(i)) return@mapNotNull null
            val format = group.getTrackFormat(i)
            val label = if (type == C.TRACK_TYPE_VIDEO) {
                if (format.height <= 0) return@mapNotNull null
                "${format.height}p"
            } else {
                val lang = format.language?.takeUnless { it == "und" }
                    ?.let { Locale.forLanguageTag(it).displayLanguage }
                format.label?.takeIf { it.isNotBlank() } ?: lang?.ifBlank { null } ?: "Track ${i + 1}"
            }
            Choice(label, group, i)
        }
    }
    return if (type == C.TRACK_TYPE_VIDEO) options.distinctBy { it.label }
        .sortedByDescending { it.group.getTrackFormat(it.index).height } else options
}

private val forcedLabel = Regex("""\bforced\b|\bsigns?\s*(?:&|and|/)\s*songs?\b""", RegexOption.IGNORE_CASE)
private val englishLabel = Regex("""\b(?:english|eng|en)\b""", RegexOption.IGNORE_CASE)

internal data class TrackKey(val label: String, val language: String?, val forced: Boolean)

private fun Choice.key(): TrackKey {
    val format = group.getTrackFormat(index)
    val language = format.language?.lowercase(Locale.ROOT)?.takeUnless { it == "und" }
    return TrackKey(label.trim().lowercase(Locale.ROOT), language,
        (format.selectionFlags and C.SELECTION_FLAG_FORCED) != 0 || forcedLabel.containsMatchIn(label))
}

// Track groups belong to one stream. Keep only the user's intent for this player session.
internal class PlaybackChoices {
    val selected = mutableMapOf<Int, TrackKey>()
    var captionsOff = false

    fun restore(player: Player, tracks: Tracks): List<String> {
        val missing = mutableListOf<String>()
        val builder = player.trackSelectionParameters.buildUpon()
        if (captionsOff) builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        for ((type, wanted) in selected) {
            val candidates = tracks.choices(type).filter { it.key().forced == wanted.forced }
            val match = if (type == C.TRACK_TYPE_VIDEO) {
                candidates.firstOrNull { it.key().label == wanted.label }
            } else {
                candidates.firstOrNull { it.key() == wanted }
                    ?: candidates.singleOrNull { wanted.language != null && it.key().language == wanted.language }
                    ?: candidates.singleOrNull { it.key().label == wanted.label &&
                        (wanted.language == null || it.key().language == null) }
            }
            if (match == null) {
                missing += when (type) {
                    C.TRACK_TYPE_VIDEO -> "quality"
                    C.TRACK_TYPE_AUDIO -> "audio track"
                    else -> "subtitles"
                }
            } else {
                builder.setTrackTypeDisabled(type, false)
                    .setOverrideForType(TrackSelectionOverride(match.group.mediaTrackGroup, match.index))
            }
        }
        player.trackSelectionParameters = builder.build()
        return missing
    }
}

internal fun Player.preferFullEnglish(tracks: Tracks) {
    val params = trackSelectionParameters
    if (C.TRACK_TYPE_TEXT in params.disabledTrackTypes ||
        params.overrides.values.any { it.type == C.TRACK_TYPE_TEXT }) return

    val full = tracks.choices(C.TRACK_TYPE_TEXT).firstOrNull { choice ->
        val format = choice.group.getTrackFormat(choice.index)
        val lang = format.language?.substringBefore('-')?.lowercase(Locale.ROOT)
        val english = when (lang) {
            "en", "eng" -> true
            null, "", "und" -> englishLabel.containsMatchIn(choice.label)
            else -> false
        }
        english && (format.selectionFlags and C.SELECTION_FLAG_FORCED) == 0 &&
            !forcedLabel.containsMatchIn(choice.label)
    } ?: return
    trackSelectionParameters = params.buildUpon()
        .setOverrideForType(TrackSelectionOverride(full.group.mediaTrackGroup, full.index))
        .build()
}

@Composable
private fun Pick(name: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, null)
        Spacer(Modifier.width(12.dp))
        Text(name)
    }
}

@Composable
internal fun TrackOptions(
    section: String, choices: PlaybackChoices, style: CaptionStyle, preview: (CaptionStyle) -> Unit,
    saveStyle: () -> Unit, player: Player, tracks: Tracks, videoHeight: Int, mode: AudioMode, modes: Set<AudioMode>,
    changeMode: (AudioMode) -> Unit, dismiss: () -> Unit, setVolume: (Float) -> Unit
) {
    var parameters by remember(player) { mutableStateOf(player.trackSelectionParameters) }
    var volume by remember(player) { mutableFloatStateOf(player.volume) }
    if (section == "Volume") {
        Surface(Modifier.width(224.dp), shape = androidx.compose.foundation.shape.CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Slider(volume, { volume = it; player.volume = it; setVolume(it) },
                    Modifier.weight(1f).semantics { contentDescription = "Player volume" })
                Text("${(volume * 100).toInt()}%", Modifier.width(50.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
        return
    }
    Surface(Modifier.width(260.dp).heightIn(max = 320.dp), shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(section, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(dismiss) { Text("Done") }
                }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (section == "Subtitles") {
                        Text("Text size · ${style.size}%", style = MaterialTheme.typography.labelLarge)
                        Slider(style.size.toFloat(), { preview(style.copy(size = it.roundToInt())) },
                            Modifier.semantics { contentDescription = "Subtitle text size" },
                            valueRange = 50f..200f, steps = 29, onValueChangeFinished = saveStyle)
                        Text("From bottom · ${style.bottom}%", style = MaterialTheme.typography.labelLarge)
                        Slider(style.bottom.toFloat(), { preview(style.copy(bottom = it.roundToInt())) },
                            Modifier.semantics { contentDescription = "Subtitle distance from bottom" },
                            valueRange = 0f..80f, steps = 79, onValueChangeFinished = saveStyle)
                        TextButton({
                            preview(CaptionStyle())
                            saveStyle()
                        }) { Text("Reset size and position") }
                        HorizontalDivider()
                    }
                    for ((type, heading) in listOf(C.TRACK_TYPE_VIDEO to "Quality",
                        C.TRACK_TYPE_AUDIO to "Audio track", C.TRACK_TYPE_TEXT to "Subtitles")) {
                        if (heading != section) continue
                        val options = remember(tracks, type) { tracks.choices(type) }
                        if (type == C.TRACK_TYPE_AUDIO) {
                            for (alternate in modes - mode) {
                                Pick(if (alternate == AudioMode.SUB) "Original audio" else "Dubbed audio", false) {
                                    dismiss()
                                    choices.selected.remove(C.TRACK_TYPE_AUDIO)
                                    changeMode(alternate)
                                }
                            }
                            if (options.isEmpty()) {
                                Pick("Current audio", true) {}
                                continue
                            }
                        }
                        if (options.isEmpty()) {
                            Text(if (type == C.TRACK_TYPE_TEXT) "No selectable subtitles on this stream."
                                else if (videoHeight > 0) "Auto · ${videoHeight}p" else "Quality is controlled by the source.", Modifier.padding(vertical = 10.dp))
                            continue
                        }
                        val disabled = type in parameters.disabledTrackTypes
                        val override = parameters.overrides.values.firstOrNull { it.type == type }
                        fun choose(choice: Choice?, off: Boolean = false) {
                            if (type == C.TRACK_TYPE_TEXT) choices.captionsOff = off
                            if (choice == null) choices.selected.remove(type)
                            else choices.selected[type] = choice.key()
                            val builder = player.trackSelectionParameters.buildUpon()
                                .clearOverridesOfType(type).setTrackTypeDisabled(type, off)
                            if (choice != null) builder.setOverrideForType(
                                TrackSelectionOverride(choice.group.mediaTrackGroup, choice.index))
                            parameters = builder.build()
                            player.trackSelectionParameters = parameters
                        }
                        Column(Modifier.selectableGroup()) {
                            if (type == C.TRACK_TYPE_TEXT) Pick("Off", disabled) { choose(null, true) }
                            else Pick(when {
                                type != C.TRACK_TYPE_VIDEO -> "Default"
                                override == null && videoHeight > 0 -> "Auto · ${videoHeight}p"
                                else -> "Auto"
                            }, override == null) { choose(null) }
                            options.forEach { choice ->
                                val selected = !disabled && if (override != null)
                                    override.mediaTrackGroup == choice.group.mediaTrackGroup && choice.index in override.trackIndices
                                else type == C.TRACK_TYPE_TEXT && choice.group.isTrackSelected(choice.index)
                                Pick(choice.label, selected) { choose(choice) }
                            }
                        }
                    }
                }
            }
        }
    }
