@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.javboss.tv.ui.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

/** 让 TV 的控制层完全独立于实际解码器。 */
interface PlayerEngine {
    var onError: () -> Unit
    val isPlaying: Boolean
    val isBuffering: Boolean
    val positionMs: Long
    val durationMs: Long
    val decoderStatus: String
    val subtitlesAvailable: Boolean
    val subtitlesEnabled: Boolean
    fun createView(context: Context): View
    fun play(url: String, startPositionMs: Long = 0)
    fun setPlaying(playing: Boolean)
    fun seekTo(positionMs: Long)
    fun setSubtitlesEnabled(enabled: Boolean)
    fun stop()
    fun release()
}

class ExoPlayerEngine(context: Context, cookieHeader: String) : PlayerEngine {
    private val player: ExoPlayer
    private var subtitleEnabled = true
    private var decoderName: String? = null
    override var onError: () -> Unit = {}

    init {
        val factory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(mapOf("Cookie" to cookieHeader))
            .setUserAgent("JavBossTV/0.2")
        player = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(factory))
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = onError()
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                this@ExoPlayerEngine.decoderName = decoderName
            }
        })
    }

    override val isPlaying get() = player.isPlaying
    override val isBuffering get() = player.playbackState == Player.STATE_BUFFERING
    override val positionMs get() = player.currentPosition.coerceAtLeast(0)
    override val durationMs get() = player.duration.coerceAtLeast(0)
    override val decoderStatus get() = decoderName?.let {
        if (it.startsWith("OMX.google.") || it.startsWith("c2.android.")) "软件解码" else "硬件解码"
    } ?: "解码器初始化中"
    override val subtitlesAvailable get() = player.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT }
    override val subtitlesEnabled get() = subtitleEnabled
    override fun createView(context: Context): View = PlayerView(context).apply { useController = false; player = this@ExoPlayerEngine.player }
    override fun play(url: String, startPositionMs: Long) { player.setMediaItem(MediaItem.fromUri(url), startPositionMs); player.prepare(); player.playWhenReady = true }
    override fun setPlaying(playing: Boolean) { if (playing) player.play() else player.pause() }
    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    override fun setSubtitlesEnabled(enabled: Boolean) {
        subtitleEnabled = enabled
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled).build()
    }
    override fun stop() = player.stop()
    override fun release() = player.release()
}

class VlcPlayerEngine(context: Context) : PlayerEngine {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val libVlc = LibVLC(context, arrayListOf("--no-stats"))
    private val player = MediaPlayer(libVlc)
    private var pendingSeekMs = -1L
    private var lastSubtitleTrackId = -1
    @Volatile private var buffering = false
    override var onError: () -> Unit = {}

    init {
        player.setEventListener { event -> when (event.type) {
            MediaPlayer.Event.Playing -> if (pendingSeekMs > 0) { player.time = pendingSeekMs; pendingSeekMs = -1L }
            MediaPlayer.Event.Buffering -> buffering = event.buffering < 100f
            MediaPlayer.Event.EncounteredError -> mainHandler.post { onError() }
            else -> Unit
        } }
    }
    override val isPlaying get() = player.isPlaying
    override val isBuffering get() = buffering
    override val positionMs get() = player.time.coerceAtLeast(0)
    override val durationMs get() = player.length.coerceAtLeast(0)
    override val decoderStatus get() = "自动（MediaCodec 硬解优先）"
    override val subtitlesAvailable get() = player.spuTracksCount > 0
    override val subtitlesEnabled get() = player.spuTrack >= 0
    override fun createView(context: Context): View = VLCVideoLayout(context).also { player.attachViews(it, null, false, false) }
    override fun play(url: String, startPositionMs: Long) {
        pendingSeekMs = startPositionMs
        val media = Media(libVlc, Uri.parse(url)); player.media = media; media.release(); player.play()
    }
    override fun setPlaying(playing: Boolean) { if (playing) player.play() else player.pause() }
    override fun seekTo(positionMs: Long) { player.time = positionMs }
    override fun setSubtitlesEnabled(enabled: Boolean) {
        if (enabled) {
            val track = player.spuTracks?.firstOrNull { it.id >= 0 }?.id ?: lastSubtitleTrackId.takeIf { it >= 0 } ?: return
            player.setSpuTrack(track)
        } else { lastSubtitleTrackId = player.spuTrack; player.setSpuTrack(-1) }
    }
    override fun stop() = player.stop()
    override fun release() {
        runCatching { player.stop(); player.detachViews(); player.release(); libVlc.release() }
    }
}
