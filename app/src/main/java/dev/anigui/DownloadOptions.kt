package dev.anigui

import android.app.*
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.media3.common.C
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.hls.playlist.*
import androidx.media3.exoplayer.upstream.ParsingLoadable
import kotlinx.coroutines.*
import java.io.IOException

internal data class DownloadPick(val quality: String = "", val audio: String = "", val subtitle: String = "")

internal data class MenuTracks(val quality: Map<String, Int>, val audio: Map<String, Int>,
    val subtitles: Map<String, Int>, val captions: Map<String, Caption>) {
    fun supports(p: DownloadPick) = (p.quality.isEmpty() || p.quality in quality) &&
        (p.audio.isEmpty() || p.audio in audio) &&
        (p.subtitle in listOf("", "Off") || p.subtitle in subtitles || p.subtitle in captions)
}

internal fun Source.menuTracks(): MenuTracks {
    val playlist = if (hls) ParsingLoadable.load(
        DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers).createDataSource(),
        HlsPlaylistParser(), Uri.parse(address), C.DATA_TYPE_MANIFEST) as? HlsMultivariantPlaylist else null
    fun names(list: List<HlsMultivariantPlaylist.Rendition>) = buildMap {
        list.forEachIndexed { index, track ->
            val label = track.format.label ?: track.name
            val name = if (track.format.selectionFlags and C.SELECTION_FLAG_FORCED != 0 &&
                !label.contains("forced", true)) "$label (Forced)" else label
            putIfAbsent(name, index)
        }
    }
    val quality = buildMap {
        playlist?.variants?.forEachIndexed { i, v ->
            val f = v.format
            putIfAbsent(if (f.height > 0) "${f.height}p" else if (f.bitrate > 0) "${f.bitrate / 1000} kbps" else "Video ${i+1}", i)
        }
    }
    return MenuTracks(quality, names(playlist?.audios.orEmpty()), names(playlist?.subtitles.orEmpty()),
        captions.associateBy { it.label })
}

internal suspend fun inspectTracks(episodes: Episodes, selection: Selection, mode: AudioMode): MenuTracks =
    withContext(Dispatchers.IO) {
        for (source in episodes.resolve(selection, mode)) {
            ensureActive()
            try { return@withContext source.menuTracks() } catch (_: IOException) { }
        }
        throw IOException()
    }

internal fun Context.downloadNotice(item: OfflineEpisode, remove: Boolean) {
    val manager = getSystemService(NotificationManager::class.java)
    val tag = item.dir.name
    if (remove) { manager.cancel(tag, 1); return }
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
        != PackageManager.PERMISSION_GRANTED) return
    val channel = "episodes"
    manager.createNotificationChannel(NotificationChannel(channel, "Episode downloads", NotificationManager.IMPORTANCE_LOW))
    val notice = Notification.Builder(this, channel).setSmallIcon(R.drawable.download)
        .setContentTitle("${item.selection.show.title} · Episode ${item.selection.number}")
        .setContentText(if (item.source != null) "Ready to watch offline" else item.status + (item.percent?.let { " · $it%" } ?: ""))
        .setOngoing(item.active).setOnlyAlertOnce(true).setAutoCancel(!item.active)
        .setContentIntent(PendingIntent.getActivity(this, 0, android.content.Intent(this, MainActivity::class.java)
            .putExtra("downloads", true), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    if (item.active) notice.setProgress(100, item.percent ?: 0, item.percent == null)
    try { manager.notify(tag, 1, notice.build()) } catch (_: SecurityException) { }
}
