package dev.anigui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}
private val downloads = Semaphore(3)

internal suspend fun loadArt(url: String, width: Int): Bitmap? = withContext(Dispatchers.IO) {
    val key = "$width:$url"
    cache.get(key)?.let { return@withContext it }
    downloads.withPermit {
        cache.get(key)?.let { return@withPermit it }
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 6000
            connection.readTimeout = 8000
            if (connection.responseCode != 200) return@withPermit null
            val bytes = connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16384)
                while (true) {
                    ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (out.size() + n > 6 * 1024 * 1024) return@withPermit null
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            if (opts.outWidth !in 1..16384 || opts.outHeight !in 1..16384) return@withPermit null
            opts.inJustDecodeBounds = false
            opts.inSampleSize = 1
            while (opts.outWidth / opts.inSampleSize > width * 2 ||
                opts.outHeight / opts.inSampleSize > width * 2) {
                opts.inSampleSize = opts.inSampleSize * 2
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { cache.put(key, it) }
        } finally {
            connection.disconnect()
        }
    }
}

@Composable
internal fun Artwork(show: Show, modifier: Modifier, wide: Boolean = false) {
    val urls = if (wide) listOfNotNull(show.banner, show.cover) else listOfNotNull(show.cover, show.banner)
    key(urls, wide) {
        val bitmap by produceState<Bitmap?>(null) {
            withContext(Dispatchers.Main.immediate) {
                for (url in urls.distinct()) {
                    if (!url.startsWith("https://")) continue
                    try {
                        value = loadArt(url, if (wide) 960 else 200)
                        if (value != null) break
                    } catch (_: IOException) { continue }
                }
            }
        }
        Box(modifier) {
            val art = bitmap
            if (art == null) Landscape(show.key.hashCode() and Int.MAX_VALUE, Modifier.matchParentSize())
            else Image(art.asImageBitmap(), null, Modifier.matchParentSize().testTag("art-${show.key}"),
                contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun ProgrammeHero(show: Show, episode: String?, position: Long, open: () -> Unit, artwork: Modifier = Modifier, play: () -> Unit) {
    val theme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gutter = pageGutter(maxWidth)
        val landscape = maxWidth >= 640.dp && LocalDensity.current.fontScale < 1.6f
        val poster = show.banner == null && show.cover != null
        val artWidth = if (poster) 156.dp else (maxWidth * .46f).coerceAtMost(590.dp)
        val shape = RoundedCornerShape(if (landscape) 26.dp else 20.dp)
        val panel = Modifier.padding(horizontal = gutter).padding(top = 20.dp)
            .fillMaxWidth().clip(shape).background(theme.surfaceContainer)
        @Composable fun description(modifier: Modifier) {
            Column(modifier.padding(if (landscape) 24.dp else 16.dp)) {
                Column(Modifier.fillMaxWidth().clickable(onClick = open)) {
                    Text(if (episode == null) "Featured" else "Continue watching",
                        style = MaterialTheme.typography.labelLarge, color = theme.primary)
                    Text(show.title, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.headlineMedium,
                        maxLines = if (landscape) 3 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
                    val info = if (episode == null) show.metadata else "Episode $episode   ·   ${clockTime(position)}"
                    if (info.isNotBlank()) Text(info, style = MaterialTheme.typography.bodyMedium, color = theme.onSurfaceVariant)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.widthIn(max = 400.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(if (episode == null) open else play, Modifier.weight(1f).heightIn(min = 50.dp),
                        shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(10.dp)) {
                        if (episode != null) Icon(Icons.Default.PlayArrow, null)
                        Text(if (episode == null) "View series" else " Resume")
                    }
                    if (episode != null) TextButton(open) { Text("Episodes ›") }
                }
            }
        }
        if (landscape) {
            Row(panel.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                Artwork(show, Modifier.width(artWidth).heightIn(min = 232.dp).fillMaxHeight().then(artwork).clickable(onClick = open), wide = !poster)
                description(Modifier.weight(1f))
            }
        } else {
            Column(panel) {
                if (poster) {
                    Box(Modifier.fillMaxWidth().background(theme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                        Artwork(show, Modifier.width(128.dp).aspectRatio(2f / 3).then(artwork).clickable(onClick = open))
                    }
                } else Artwork(show, Modifier.fillMaxWidth().aspectRatio(2.2f).then(artwork).clickable(onClick = open), wide = true)
                description(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun PosterRow(shows: List<Show>, columns: Int, gutter: androidx.compose.ui.unit.Dp, artwork: @Composable (String) -> Modifier, open: (Show) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = gutter).padding(bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (show in shows) {
            Column(Modifier.weight(1f).clickable { open(show) }) {
                Artwork(show, Modifier.fillMaxWidth().aspectRatio(2f / 3).then(artwork(show.key)).clip(RoundedCornerShape(8.dp)))
                Text(show.title, Modifier.padding(top = 8.dp), maxLines = 3, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
        repeat(columns - shows.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
internal fun SeriesBanner(content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // A fixed aspect ratio can overflow the height limit on wide tablets.
        val height = (maxWidth / 2.25f).coerceAtMost(252.dp)
        Box(Modifier.fillMaxWidth().height(height).testTag("series-banner"), content = content)
    }
}
