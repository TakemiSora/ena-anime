package dev.anigui

import android.app.Instrumentation
import android.graphics.ImageFormat
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal fun Instrumentation.checkPlayer(source: Source): String {
    val done = CountDownLatch(1)
    val main = Handler(Looper.getMainLooper())
    var outcome = "timeout"
    var frames = 0
    lateinit var images: ImageReader
    lateinit var player: ExoPlayer
    runOnMainSync {
        images = ImageReader.newInstance(1280, 720, ImageFormat.PRIVATE, 3)
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(source.headers)
        player = ExoPlayer.Builder(targetContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build()
        player.volume = 0f
        images.setOnImageAvailableListener({
            it.acquireLatestImage()?.use {
                frames++
                if (frames >= 3 && player.currentPosition >= 1000) {
                    outcome = "framesDecoded"
                    done.countDown()
                }
            }
        }, main)
        player.setVideoSurface(images.surface)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val failure = error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
                outcome = failure?.let { "HTTP_${it.responseCode}" } ?: error.errorCodeName
                done.countDown()
            }
        })
        player.setMediaItem(source.mediaItem())
        player.prepare()
        player.play()
    }
    try {
        done.await(25, TimeUnit.SECONDS)
    } finally {
        runOnMainSync {
            images.setOnImageAvailableListener(null, null)
            player.release()
            images.close()
        }
    }
    return outcome
}
