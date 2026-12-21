package dev.anigui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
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
    section: String, player: Player, tracks: Tracks, mode: AudioMode, modes: Set<AudioMode>,
    changeMode: (AudioMode) -> Unit, dismiss: () -> Unit, setVolume: (Float) -> Unit
) {
    var parameters by remember(player) { mutableStateOf(player.trackSelectionParameters) }
    var volume by remember(player) { mutableFloatStateOf(player.volume) }
    Box(Modifier.fillMaxSize().clickable(onClick = dismiss))
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        Surface(Modifier.widthIn(max = 300.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(section, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(dismiss) { Text("Done") }
                }
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (section == "Volume") {
                    Text("Player volume · ${(volume * 100).toInt()}%")
                    Slider(volume, { volume = it; player.volume = it; setVolume(it) })
                    }
                    for ((type, heading) in listOf(C.TRACK_TYPE_VIDEO to "Quality",
                        C.TRACK_TYPE_AUDIO to "Audio track", C.TRACK_TYPE_TEXT to "Subtitles")) {
                        if (heading != section) continue
                        val options = remember(tracks, type) { tracks.choices(type) }
                        if (type == C.TRACK_TYPE_AUDIO) {
                            for (alternate in modes - mode) {
                                Pick(if (alternate == AudioMode.SUB) "Original audio" else "Dubbed audio", false) {
                                    dismiss()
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
                                else "Quality is controlled by the source.", Modifier.padding(vertical = 10.dp))
                            continue
                        }
                        val disabled = type in parameters.disabledTrackTypes
                        val override = parameters.overrides.values.firstOrNull { it.type == type }
                        fun choose(choice: Choice?, off: Boolean = false) {
                            val builder = player.trackSelectionParameters.buildUpon()
                                .clearOverridesOfType(type).setTrackTypeDisabled(type, off)
                            if (choice != null) builder.setOverrideForType(
                                TrackSelectionOverride(choice.group.mediaTrackGroup, choice.index))
                            parameters = builder.build()
                            player.trackSelectionParameters = parameters
                        }
                        Column(Modifier.selectableGroup()) {
                            if (type == C.TRACK_TYPE_TEXT) Pick("Off", disabled) { choose(null, true) }
                            else Pick(if (type == C.TRACK_TYPE_VIDEO) "Auto" else "Default", override == null) { choose(null) }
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
}
