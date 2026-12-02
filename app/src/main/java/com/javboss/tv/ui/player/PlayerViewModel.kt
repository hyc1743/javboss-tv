package com.javboss.tv.ui.player

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.javboss.tv.JavBossApp
import com.javboss.tv.data.EngineMode
import com.javboss.tv.data.HlsResolution
import com.javboss.tv.data.PlaybackSourceItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PlayerUiState(
    val sources: List<PlaybackSourceItem> = emptyList(),
    val selectedSourceIndex: Int = 0,
    val hlsResolution: HlsResolution = HlsResolution.FULL_HD,
    val playbackGeneration: Int = 0,
    val locationId: Long = 0,
    val videoCodec: String = "",
    val audioCodec: String = "",
    val loading: Boolean = true,
    val error: String? = null,
    val engineMode: EngineMode = EngineMode.AUTO,
    val activeEngine: EngineMode = EngineMode.EXO,
    val fallbackPositionMs: Long = 0,
    // 服务端字幕状态
    val externalSubtitle: ExternalSubtitle? = null,
    val subtitleVersion: Int = 0,
    val subtitleEnabledDefault: Boolean = true,
    val subtitleOffsetMs: Long = 0,
    val subtitleSavedTrack: String = "",
    val subtitleStatusText: String = "",
    val subtitleLoading: Boolean = false,
) {
    val activeSource: PlaybackSourceItem?
        get() = sources.getOrNull(selectedSourceIndex)

    val activePlayUrl: String?
        get() = activeSource?.urlWithResolution(hlsResolution)

    val activeSourceBadge: String
        get() {
            val src = activeSource ?: return ""
            return if (src.isHls) "HLS ${hlsResolution.label.substringBefore("（")}" else src.label
        }
}

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val appContext = app
    private val container = (app as JavBossApp).container

    /** 独立于 ViewModel 生命周期的收尾作用域，确保退出播放页时最后一条观看时长上报不被取消 */
    private val flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var uiState by mutableStateOf(PlayerUiState())
        private set

    val cookieHeader: String get() = container.cookieJar.cookieHeader()

    private var currentVideoId: Long = 0L
    private var watchTracker: WatchTimeTracker? = null
    private var subtitleJob: Job? = null

    fun load(videoId: Long, locationId: Long = 0L) {
        currentVideoId = videoId
        viewModelScope.launch {
            try {
                val resolved = container.videoRepository.resolvePlayback(videoId, locationId)
                if (resolved.sources.isEmpty()) {
                    uiState = PlayerUiState(loading = false, error = "没有可用的播放源")
                } else {
                    val mode = container.settings.engineMode
                    val resolution = container.settings.hlsResolution
                    val activeEngine = if (mode == EngineMode.VLC) EngineMode.VLC else EngineMode.EXO
                    uiState = PlayerUiState(
                        sources = resolved.sources,
                        selectedSourceIndex = 0,
                        hlsResolution = resolution,
                        playbackGeneration = 1,
                        locationId = resolved.locationId,
                        videoCodec = resolved.videoCodec,
                        audioCodec = resolved.audioCodec,
                        loading = false,
                        engineMode = mode,
                        activeEngine = activeEngine,
                    )
                    watchTracker = WatchTimeTracker(
                        createSession = { container.videoRepository.createPlaybackSession(videoId, resolved.locationId) },
                        reportSession = { sid, ms -> container.videoRepository.reportPlaybackSession(videoId, sid, ms) },
                    )
                    container.videoRepository.reportPlay(videoId)
                    loadServerSubtitle(manual = false)
                }
            } catch (e: Exception) {
                uiState = PlayerUiState(loading = false, error = e.message ?: "获取播放源失败")
            }
        }
    }

    // ---------------- 播放源 / 画质 / 引擎切换 ----------------

    fun selectSource(index: Int, positionMs: Long) {
        if (index !in uiState.sources.indices) return
        uiState = uiState.copy(
            selectedSourceIndex = index,
            fallbackPositionMs = positionMs,
            playbackGeneration = uiState.playbackGeneration + 1,
        )
    }

    fun selectHlsResolution(resolution: HlsResolution, positionMs: Long) {
        viewModelScope.launch { container.settings.saveHlsResolution(resolution) }
        val hlsIdx = uiState.sources.indexOfFirst { it.isHls }
        val nextIndex = if (uiState.activeSource?.isHls == true) uiState.selectedSourceIndex
        else if (hlsIdx >= 0) hlsIdx else uiState.selectedSourceIndex
        uiState = uiState.copy(
            hlsResolution = resolution,
            selectedSourceIndex = nextIndex,
            fallbackPositionMs = positionMs,
            playbackGeneration = uiState.playbackGeneration + 1,
        )
    }

    /** 自动容错：先切下一个播放源（直连 → HLS），全失败且 AUTO 模式则切 libVLC */
    fun handlePlaybackError(positionMs: Long) {
        val s = uiState
        if (s.selectedSourceIndex + 1 < s.sources.size) {
            uiState = s.copy(
                selectedSourceIndex = s.selectedSourceIndex + 1,
                fallbackPositionMs = positionMs,
                playbackGeneration = s.playbackGeneration + 1,
            )
        } else if (s.engineMode == EngineMode.AUTO && s.activeEngine != EngineMode.VLC) {
            switchToVlc(positionMs)
        } else {
            failPlayback("所有播放源均播放失败")
        }
    }

    fun switchToVlc(startPositionMs: Long) {
        uiState = uiState.copy(
            activeEngine = EngineMode.VLC,
            selectedSourceIndex = 0,
            fallbackPositionMs = startPositionMs,
            playbackGeneration = uiState.playbackGeneration + 1,
            externalSubtitle = null,
        )
        loadServerSubtitle(manual = false, cacheOnly = true)
    }

    fun selectEngineMode(mode: EngineMode, positionMs: Long) {
        viewModelScope.launch { container.settings.saveEngineMode(mode) }
        val nextEngine = if (mode == EngineMode.VLC) EngineMode.VLC else EngineMode.EXO
        val engineChanged = nextEngine != uiState.activeEngine
        uiState = uiState.copy(
            engineMode = mode,
            activeEngine = nextEngine,
            fallbackPositionMs = positionMs,
            playbackGeneration = if (engineChanged) uiState.playbackGeneration + 1 else uiState.playbackGeneration,
            externalSubtitle = if (engineChanged) null else uiState.externalSubtitle,
        )
        if (engineChanged) {
            loadServerSubtitle(manual = false, cacheOnly = true)
        }
    }

    // ---------------- 观看时长上报 ----------------

    fun onPlayingStateChanged(isPlaying: Boolean) {
        watchTracker?.onPlayingChanged(isPlaying)
    }

    fun flushWatchTime() {
        val tracker = watchTracker ?: return
        flushScope.launch { tracker.flush() }
    }

    // ---------------- 服务端字幕 ----------------

    private fun subtitleFormatFor(engine: EngineMode): String =
        if (engine == EngineMode.VLC) "srt" else "vtt"

    fun loadServerSubtitle(manual: Boolean, cacheOnly: Boolean = false) {
        val videoId = currentVideoId
        if (videoId <= 0) return
        subtitleJob?.cancel()
        subtitleJob = viewModelScope.launch {
            val activeEngine = uiState.activeEngine
            val format = subtitleFormatFor(activeEngine)
            uiState = uiState.copy(
                subtitleLoading = true,
                subtitleStatusText = if (manual) "正在从服务端搜索字幕…" else "检查服务端字幕…",
            )
            try {
                val settings = container.videoRepository.getSubtitleSettings(videoId)
                val initialTrack = settings?.track ?: uiState.subtitleSavedTrack
                val initialOffset = settings?.offsetMs ?: uiState.subtitleOffsetMs
                uiState = uiState.copy(
                    subtitleOffsetMs = initialOffset,
                    subtitleSavedTrack = initialTrack,
                    subtitleEnabledDefault = initialTrack != "off",
                )

                val resolved = container.videoRepository.resolveSubtitle(
                    videoId = videoId,
                    locationId = uiState.locationId,
                    format = format,
                    manual = manual,
                    cacheOnly = cacheOnly,
                )
                if (resolved == null) {
                    uiState = uiState.copy(subtitleLoading = false, subtitleStatusText = "")
                    return@launch
                }

                val savedTrack = resolved.savedTrack.ifBlank { initialTrack }
                val offsetMs = resolved.offsetMs
                val bytes = resolved.content
                if (bytes != null && bytes.isNotEmpty()) {
                    val file = withContext(Dispatchers.IO) {
                        val dir = File(appContext.cacheDir, "subtitles").apply { mkdirs() }
                        val ext = if (format == "srt") "srt" else "vtt"
                        File(dir, "video_${videoId}_${uiState.subtitleVersion + 1}.$ext").apply {
                            writeBytes(bytes)
                        }
                    }
                    val subtitle = ExternalSubtitle(
                        file = file,
                        format = format,
                        language = resolved.language,
                        label = resolved.filename.ifBlank { resolved.language.ifBlank { "服务端字幕" } },
                        key = resolved.key,
                        offsetMs = offsetMs,
                    )
                    val enableNow = manual || resolved.downloaded || savedTrack != "off"
                    uiState = uiState.copy(
                        externalSubtitle = subtitle,
                        subtitleVersion = uiState.subtitleVersion + 1,
                        subtitleEnabledDefault = enableNow,
                        subtitleOffsetMs = offsetMs,
                        subtitleSavedTrack = if (enableNow && subtitle.key.isNotBlank()) subtitle.key else savedTrack,
                        subtitleLoading = false,
                        subtitleStatusText = "已加载：${subtitle.label}",
                    )
                    if (manual && subtitle.key.isNotBlank()) {
                        container.videoRepository.updateSubtitleSettings(videoId, track = subtitle.key)
                    }
                } else {
                    val statusText = when (resolved.status) {
                        "disabled" -> "未开启自动下载（可手动搜索）"
                        "not_found" -> "未找到匹配字幕"
                        "ambiguous" -> "无法自动匹配字幕（分段或无番号）"
                        "existing" -> "本地存在非 SRT 字幕"
                        else -> "暂无可用字幕"
                    }
                    uiState = uiState.copy(
                        subtitleOffsetMs = offsetMs,
                        subtitleSavedTrack = savedTrack,
                        subtitleLoading = false,
                        subtitleStatusText = statusText,
                    )
                }
            } catch (e: Exception) {
                uiState = uiState.copy(
                    subtitleLoading = false,
                    subtitleStatusText = e.message ?: "字幕加载失败",
                )
            }
        }
    }

    fun persistSubtitleEnabled(enabled: Boolean) {
        val videoId = currentVideoId
        if (videoId <= 0) return
        val nextTrack = if (!enabled) "off" else uiState.externalSubtitle?.key.orEmpty()
        uiState = uiState.copy(subtitleEnabledDefault = enabled, subtitleSavedTrack = nextTrack)
        viewModelScope.launch {
            container.videoRepository.updateSubtitleSettings(videoId, track = nextTrack)
        }
    }

    fun adjustSubtitleOffset(deltaMs: Long, engine: PlayerEngine) {
        val videoId = currentVideoId
        if (videoId <= 0) return
        val nextOffset = (uiState.subtitleOffsetMs + deltaMs).coerceIn(-3_600_000L, 3_600_000L)
        applySubtitleOffset(nextOffset, engine)
    }

    fun resetSubtitleOffset(engine: PlayerEngine) {
        if (currentVideoId <= 0) return
        applySubtitleOffset(0L, engine)
    }

    private fun applySubtitleOffset(offsetMs: Long, engine: PlayerEngine) {
        val videoId = currentVideoId
        uiState = uiState.copy(subtitleOffsetMs = offsetMs)
        viewModelScope.launch {
            container.videoRepository.updateSubtitleSettings(videoId, offsetMs = offsetMs)
            if (uiState.activeEngine == EngineMode.VLC) {
                engine.updateSubtitleOffset(offsetMs)
            } else if (uiState.externalSubtitle != null) {
                loadServerSubtitle(manual = false, cacheOnly = true)
            }
        }
    }

    fun proxyUrl(url: String): String = container.authProxy.proxyUrl(url)

    fun failPlayback(message: String) {
        uiState = uiState.copy(error = message)
    }

    override fun onCleared() {
        watchTracker?.onPlayingChanged(false)
        flushWatchTime()
        super.onCleared()
    }
}
