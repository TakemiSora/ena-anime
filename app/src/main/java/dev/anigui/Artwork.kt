package dev.anigui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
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
internal fun Featured(shows: List<Show>, open: (Show) -> Unit) {
    val pager = rememberPagerState { shows.size }
    HorizontalPager(pager, pageSpacing = 12.dp, modifier = Modifier.padding(top = 18.dp)) { page ->
        val show = shows[page]
        Box(Modifier.fillMaxWidth().heightIn(min = 212.dp).clip(RoundedCornerShape(30.dp))
            .clickable { open(show) }) {
            Artwork(show, Modifier.matchParentSize(), wide = true)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                listOf(Color.Transparent, Color(0x44120B22), Color(0xF5120B22)))))
            Surface(Modifier.padding(16.dp), color = Color(0xCC19132A), shape = CircleShape) {
                Text("Featured", Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, top = 70.dp, bottom = 18.dp)) {
                Text(show.title, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (show.metadata.isNotBlank()) Text(show.metadata, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (shows.size > 1) Row(Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
        repeat(shows.size) {
            val active = it == pager.currentPage
            Spacer(Modifier.size(if (active) 20.dp else 6.dp, 6.dp).background(
                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape))
        }
    }
}
