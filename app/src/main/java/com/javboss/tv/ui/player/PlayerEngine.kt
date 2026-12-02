@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package com.javboss.tv.ui.player

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

/** 服务端解析并缓存到本地的外挂字幕 */
data class ExternalSubtitle(
    val file: File,
    val format: String,
    val language: String,
    val label: String,
    val key: String,
    val offsetMs: Long,
) {
    val mimeType: String
        get() = if (format.equals("srt", ignoreCase = true)) MimeTypes.APPLICATION_SUBRIP else MimeTypes.TEXT_VTT
}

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
    fun play(
        url: String,
        startPositionMs: Long = 0,
        externalSubtitle: ExternalSubtitle? = null,
        subtitlesEnabled: Boolean = true,
    )
    fun attachExternalSubtitle(subtitle: ExternalSubtitle, enabled: Boolean)
    fun updateSubtitleOffset(offsetMs: Long)
    fun setPlaying(playing: Boolean)
    fun seekTo(positionMs: Long)
    fun setSubtitlesEnabled(enabled: Boolean)
    fun stop()
    fun release()
}

/**
 * ExoPlayer 解码引擎，针对极米 Z6X（MStar/MTK SoC + 1.5–2GB RAM + 100寸 1080P DLP 投影）调优：
 * - 开启 setEnableDecoderFallback(true)，硬件解码器遇到特殊编码自动回退，减少直接报错
 * - 局域网低内存缓冲策略（上限 24s / 20MB），防止小内存投影仪 OOM 或快进卡顿
 * - 投影大屏高对比度字幕样式（白字黑描边 + 半透明暗底 + 8% 底部留白避开梯形裁切）
 */
class ExoPlayerEngine(context: Context, cookieHeader: String) : PlayerEngine {
    private val player: ExoPlayer
    private var subtitleEnabled = true
    private var decoderName: String? = null
    private var currentUrl: String? = null
    private var currentExternalSubtitle: ExternalSubtitle? = null
    override var onError: () -> Unit = {}

    init {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(mapOf("Cookie" to cookieHeader))
            .setUserAgent("JavBossTV/0.4")
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(20_000)
        // 使用 DefaultDataSource 包裹 httpFactory，同时支持带 Cookie 的 HTTP 流和本地缓存的 file:// 字幕文件
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setEnableDecoderFallback(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 10_000,
                /* maxBufferMs = */ 24_000,
                /* bufferForPlaybackMs = */ 1_200,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500,
            )
            .setTargetBufferBytes(20 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        player = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = onError()
            override fun onTracksChanged(tracks: Tracks) {
                applyExternalSubtitleOverrideIfNeeded(tracks)
            }
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                this@ExoPlayerEngine.decoderName = decoderName
            }
        })
    }

    override val isPlaying get() = player.isPlaying
    override val isBuffering get() = player.playbackState == Player.STATE_BUFFERING
    override val positionMs get() = player.currentPosition.coerceAtLeast(0)
    override val durationMs get() = player.duration.coerceAtLeast(0)
    override val decoderStatus
        get() = decoderName?.let {
            if (it.startsWith("OMX.google.") || it.startsWith("c2.android.")) "软件解码" else "硬件解码"
        } ?: "解码器初始化中"
    override val subtitlesAvailable
        get() = currentExternalSubtitle != null ||
            player.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT }
    override val subtitlesEnabled get() = subtitleEnabled

    override fun createView(context: Context): View =
        PlayerView(context).apply {
            useController = false
            player = this@ExoPlayerEngine.player
            subtitleView?.apply {
                visibility = View.VISIBLE
                setViewType(SubtitleView.VIEW_TYPE_CANVAS)
                setApplyEmbeddedStyles(false)
                setApplyEmbeddedFontSizes(false)
                setStyle(
                    CaptionStyleCompat(
                        AndroidColor.WHITE,
                        AndroidColor.argb(145, 0, 0, 0),
                        AndroidColor.TRANSPARENT,
                        CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        AndroidColor.BLACK,
                        Typeface.DEFAULT_BOLD,
                    )
                )
                setFractionalTextSize(0.056f)
                setBottomPaddingFraction(0.08f)
            }
        }

    override fun play(
        url: String,
        startPositionMs: Long,
        externalSubtitle: ExternalSubtitle?,
        subtitlesEnabled: Boolean,
    ) {
        currentUrl = url
        currentExternalSubtitle = externalSubtitle
        clearTextOverrides()
        setSubtitlesEnabled(subtitlesEnabled)
        player.setMediaItem(buildMediaItem(url, externalSubtitle), startPositionMs)
        player.prepare()
        player.playWhenReady = true
    }

    override fun attachExternalSubtitle(subtitle: ExternalSubtitle, enabled: Boolean) {
        currentExternalSubtitle = subtitle
        clearTextOverrides()
        setSubtitlesEnabled(enabled)
        val url = currentUrl ?: return
        val wasPlaying = player.playWhenReady || player.isPlaying
        val pos = player.currentPosition.coerceAtLeast(0)
        player.setMediaItem(buildMediaItem(url, subtitle), pos)
        player.prepare()
        player.playWhenReady = wasPlaying
    }

    override fun updateSubtitleOffset(offsetMs: Long) {
        // ExoPlayer 走服务端偏移后的 VTT 文件，由 ViewModel 重新拉取并调用 attachExternalSubtitle 生效
    }

    private fun buildMediaItem(url: String, externalSubtitle: ExternalSubtitle?): MediaItem {
        val builder = MediaItem.Builder().setUri(url)
        if (externalSubtitle != null && externalSubtitle.file.exists()) {
            // 始终标记 DEFAULT（显示/隐藏统一由 trackSelectionParameters 控制），
            // 避免初始关闭字幕时 selectionFlags=0 导致后续开启字幕无法被 DefaultTrackSelector 选中
            val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(externalSubtitle.file))
                .setId(EXTERNAL_SUBTITLE_ID)
                .setMimeType(externalSubtitle.mimeType)
                .setLanguage(externalSubtitle.language.ifBlank { "zh-CN" })
                .setLabel(externalSubtitle.label.ifBlank { "外挂字幕" })
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(subConfig))
        }
        return builder.build()
    }

    private fun clearTextOverrides() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
    }

    private fun applyExternalSubtitleOverrideIfNeeded(tracks: Tracks) {
        val ext = currentExternalSubtitle ?: return
        if (!subtitleEnabled) return
        val match = tracks.groups
            .asSequence()
            .filter { it.type == C.TRACK_TYPE_TEXT }
            .flatMap { group ->
                (0 until group.length).asSequence().mapNotNull { idx ->
                    val format = group.getTrackFormat(idx)
                    val idMatch = format.id?.contains(EXTERNAL_SUBTITLE_ID) == true
                    val labelMatch = ext.label.isNotBlank() && format.label == ext.label
                    if (idMatch || labelMatch) Triple(group, idx, group.isTrackSelected(idx)) else null
                }
            }
            .firstOrNull() ?: return
        if (!match.third) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(match.first.mediaTrackGroup, match.second))
                .build()
        }
    }

    override fun setPlaying(playing: Boolean) {
        if (playing) player.play() else player.pause()
    }

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    override fun setSubtitlesEnabled(enabled: Boolean) {
        subtitleEnabled = enabled
        val builder = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .setIgnoredTextSelectionFlags(0)
            .setSelectUndeterminedTextLanguage(true)
        if (enabled) {
            // Android TV / 极米系统字幕开关默认关闭导致 preferredTextLanguages 为空，显式指定中文优先
            val preferred = buildList {
                currentExternalSubtitle?.language?.takeIf { it.isNotBlank() }?.let { add(it) }
                add("zh-CN")
                add("zh-TW")
                add("zh")
            }.distinct()
            builder.setPreferredTextLanguages(*preferred.toTypedArray())
        } else {
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        }
        player.trackSelectionParameters = builder.build()
        if (enabled && currentExternalSubtitle != null) {
            applyExternalSubtitleOverrideIfNeeded(player.currentTracks)
        }
    }

    override fun stop() = player.stop()
    override fun release() = player.release()

    companion object {
        private const val EXTERNAL_SUBTITLE_ID = "javboss:external"
    }
}

/**
 * libVLC 兜底引擎，针对极米 Z6X 调优：
 * - 关闭 SPDIF 音频直通（避免投影内置哈曼卡顿音响产生爆音或音画不同步）
 * - 合理局域网缓存（1500ms）+ 多线程快速解码兜底
 * - 启用 MediaCodec 硬解但不强制（setHWDecoderEnabled(true, false)），避免 MStar 芯片花屏/绿屏
 * - 强制 UTF-8 字幕与粗描边大字号，保障百寸投影清晰度
 */
class VlcPlayerEngine(context: Context) : PlayerEngine {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val libVlc = LibVLC(
        context,
        arrayListOf(
            "--no-stats",
            "--network-caching=1500",
            "--file-caching=1000",
            "--avcodec-fast",
            "--avcodec-threads=0",
            "--no-spdif",
            "--subsdec-encoding=UTF-8",
            "--freetype-rel-fontsize=18",
            "--freetype-outline-thickness=4",
        ),
    )
    private val player = MediaPlayer(libVlc)
    private var pendingSeekMs = -1L
    private var pendingSubtitle: Pair<ExternalSubtitle, Boolean>? = null
    private var lastSubtitleTrackId = -1
    private var externalSubtitleAttached = false
    private var desiredSubtitleEnabled = true
    private var currentSubtitleOffsetMs = 0L
    @Volatile private var buffering = false
    override var onError: () -> Unit = {}

    init {
        player.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    if (pendingSeekMs > 0) {
                        player.time = pendingSeekMs
                        pendingSeekMs = -1L
                    }
                    pendingSubtitle?.let { (sub, enabled) ->
                        pendingSubtitle = null
                        mainHandler.post { applyVlcSubtitle(sub, enabled) }
                    }
                }
                MediaPlayer.Event.ESAdded -> {
                    if (event.esChangedType == IMedia.Track.Type.Text) {
                        val addedId = event.esChangedID
                        mainHandler.post {
                            runCatching {
                                if (currentSubtitleOffsetMs != 0L) {
                                    player.spuDelay = currentSubtitleOffsetMs * 1000L
                                }
                                if (desiredSubtitleEnabled) {
                                    if (player.spuTrack < 0) {
                                        val targetId = addedId.takeIf { it >= 0 }
                                            ?: player.spuTracks?.firstOrNull { it.id >= 0 }?.id
                                        if (targetId != null) player.setSpuTrack(targetId)
                                    }
                                } else if (player.spuTrack >= 0) {
                                    lastSubtitleTrackId = player.spuTrack
                                    player.setSpuTrack(-1)
                                }
                            }
                        }
                    }
                }
                MediaPlayer.Event.Buffering -> buffering = event.buffering < 100f
                MediaPlayer.Event.EncounteredError -> mainHandler.post { onError() }
                else -> Unit
            }
        }
    }

    override val isPlaying get() = player.isPlaying
    override val isBuffering get() = buffering
    override val positionMs get() = player.time.coerceAtLeast(0)
    override val durationMs get() = player.length.coerceAtLeast(0)
    override val decoderStatus get() = "自动（MediaCodec 硬解优先）"
    override val subtitlesAvailable get() = externalSubtitleAttached || player.spuTracksCount > 0
    override val subtitlesEnabled
        get() = player.spuTrack >= 0 || (externalSubtitleAttached && desiredSubtitleEnabled && player.spuTracksCount == 0)

    override fun createView(context: Context): View =
        // 第 3 参数必须为 true，启用 libVLC 独立字幕渲染 Surface，否则 MediaCodec 硬解下外挂字幕完全不可见
        VLCVideoLayout(context).also { player.attachViews(it, null, true, false) }

    override fun play(
        url: String,
        startPositionMs: Long,
        externalSubtitle: ExternalSubtitle?,
        subtitlesEnabled: Boolean,
    ) {
        pendingSeekMs = startPositionMs
        externalSubtitleAttached = false
        desiredSubtitleEnabled = subtitlesEnabled
        currentSubtitleOffsetMs = externalSubtitle?.offsetMs ?: 0L
        pendingSubtitle = externalSubtitle?.let { it to subtitlesEnabled }
        val media = Media(libVlc, Uri.parse(url)).apply {
            setHWDecoderEnabled(true, false)
        }
        player.media = media
        media.release()
        player.play()
    }

    override fun attachExternalSubtitle(subtitle: ExternalSubtitle, enabled: Boolean) {
        desiredSubtitleEnabled = enabled
        currentSubtitleOffsetMs = subtitle.offsetMs
        // 仅在真正进入播放态后再调用 addSlave；若仅设置了 media 尚未 Playing，挂起等 Playing 事件再附加
        if (player.isPlaying) {
            pendingSubtitle = null
            applyVlcSubtitle(subtitle, enabled)
        } else {
            pendingSubtitle = subtitle to enabled
        }
    }

    private fun applyVlcSubtitle(subtitle: ExternalSubtitle, enabled: Boolean) {
        if (!subtitle.file.exists()) return
        val added = runCatching {
            player.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(subtitle.file), enabled)
        }.getOrDefault(false)
        if (added) {
            externalSubtitleAttached = true
            runCatching {
                player.spuDelay = subtitle.offsetMs * 1000L
                if (!enabled) player.setSpuTrack(-1)
            }
        } else {
            pendingSubtitle = subtitle to enabled
        }
    }

    override fun updateSubtitleOffset(offsetMs: Long) {
        currentSubtitleOffsetMs = offsetMs
        runCatching { player.spuDelay = offsetMs * 1000L }
    }

    override fun setPlaying(playing: Boolean) {
        if (playing) player.play() else player.pause()
    }

    override fun seekTo(positionMs: Long) {
        player.time = positionMs
    }

    override fun setSubtitlesEnabled(enabled: Boolean) {
        desiredSubtitleEnabled = enabled
        if (enabled) {
            val track = player.spuTracks?.firstOrNull { it.id >= 0 }?.id
                ?: lastSubtitleTrackId.takeIf { it >= 0 } ?: return
            player.setSpuTrack(track)
        } else {
            lastSubtitleTrackId = player.spuTrack
            player.setSpuTrack(-1)
        }
    }

    override fun stop() = player.stop()

    override fun release() {
        runCatching { player.stop(); player.detachViews(); player.release(); libVlc.release() }
    }
}
