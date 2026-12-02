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
import com.javboss.tv.data.ResolvedSubtitle
import com.javboss.tv.data.api.ApiException
import com.javboss.tv.data.api.AuthExpiredException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException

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
    val subtitleIsError: Boolean = false,
    val subtitleToastMessage: String? = null,
    val subtitleToastVersion: Int = 0,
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
    private var subtitleRequestSeq: Long = 0L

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
        val reqSeq = ++subtitleRequestSeq
        subtitleJob?.cancel()
        subtitleJob = viewModelScope.launch {
            val activeEngine = uiState.activeEngine
            val format = subtitleFormatFor(activeEngine)
            val searchingText = if (manual) "正在从服务端搜索下载字幕…" else "检查服务端字幕…"
            uiState = uiState.copy(
                subtitleLoading = true,
                subtitleIsError = false,
                subtitleStatusText = searchingText,
                subtitleToastMessage = if (manual) "正在搜索下载字幕…" else uiState.subtitleToastMessage,
                subtitleToastVersion = if (manual) uiState.subtitleToastVersion + 1 else uiState.subtitleToastVersion,
            )
            try {
                // 手动搜索跳过额外 GET /subtitle-settings 往返，resolve 响应头已包含最新偏移和音轨偏好
                var initialTrack = uiState.subtitleSavedTrack
                var initialOffset = uiState.subtitleOffsetMs
                if (!manual) {
                    val settings = container.videoRepository.getSubtitleSettings(videoId)
                    if (reqSeq != subtitleRequestSeq) return@launch
                    if (settings != null) {
                        initialTrack = settings.track
                        initialOffset = settings.offsetMs
                        uiState = uiState.copy(
                            subtitleOffsetMs = initialOffset,
                            subtitleSavedTrack = initialTrack,
                            subtitleEnabledDefault = initialTrack != "off",
                        )
                    }
                }

                var resolved = container.videoRepository.resolveSubtitle(
                    videoId = videoId,
                    locationId = uiState.locationId,
                    format = format,
                    manual = manual,
                    cacheOnly = cacheOnly,
                )
                if (reqSeq != subtitleRequestSeq) return@launch

                // 若手动搜索在线未命中且当前尚未加载任何外挂字幕，补查一次本地同名字幕/缓存避免遗漏
                if (manual && resolved.content == null && uiState.externalSubtitle == null &&
                    (resolved.status == ResolvedSubtitle.STATUS_NOT_FOUND || resolved.status == ResolvedSubtitle.STATUS_AMBIGUOUS)
                ) {
                    val localFallback = runCatching {
                        container.videoRepository.resolveSubtitle(
                            videoId = videoId,
                            locationId = uiState.locationId,
                            format = format,
                            manual = false,
                            cacheOnly = true,
                        )
                    }.getOrNull()
                    if (reqSeq != subtitleRequestSeq) return@launch
                    if (localFallback?.content != null && localFallback.content.isNotEmpty()) {
                        resolved = localFallback
                    }
                }

                val savedTrack = resolved.savedTrack.ifBlank { initialTrack }
                val offsetMs = resolved.offsetMs
                val bytes = resolved.content
                if (bytes != null && bytes.isNotEmpty()) {
                    val nextVersion = uiState.subtitleVersion + 1
                    val file = withContext(Dispatchers.IO) {
                        val dir = File(appContext.cacheDir, "subtitles").apply { mkdirs() }
                        // 清理同视频旧版本临时字幕文件，节省投影仪存储空间
                        dir.listFiles { f -> f.name.startsWith("video_${videoId}_") }?.forEach { old ->
                            runCatching { old.delete() }
                        }
                        val ext = if (format == "srt") "srt" else "vtt"
                        File(dir, "video_${videoId}_${nextVersion}.$ext").apply {
                            writeBytes(bytes)
                        }
                    }
                    if (reqSeq != subtitleRequestSeq) return@launch
                    val subtitle = ExternalSubtitle(
                        file = file,
                        format = format,
                        language = resolved.language,
                        label = resolved.filename.ifBlank { resolved.language.ifBlank { "服务端字幕" } },
                        key = resolved.key,
                        offsetMs = offsetMs,
                    )
                    val enableNow = manual || resolved.downloaded || savedTrack != "off"
                    val loadedMsg = "已加载：${subtitle.label}"
                    uiState = uiState.copy(
                        externalSubtitle = subtitle,
                        subtitleVersion = nextVersion,
                        subtitleEnabledDefault = enableNow,
                        subtitleOffsetMs = offsetMs,
                        subtitleSavedTrack = if (enableNow && subtitle.key.isNotBlank()) subtitle.key else savedTrack,
                        subtitleLoading = false,
                        subtitleIsError = false,
                        subtitleStatusText = loadedMsg,
                        subtitleToastMessage = if (manual || resolved.downloaded) "字幕$loadedMsg" else uiState.subtitleToastMessage,
                        subtitleToastVersion = if (manual || resolved.downloaded) uiState.subtitleToastVersion + 1 else uiState.subtitleToastVersion,
                    )
                    if (manual && subtitle.key.isNotBlank()) {
                        container.videoRepository.updateSubtitleSettings(videoId, track = subtitle.key)
                    }
                } else {
                    val (statusText, isError) = when (resolved.status) {
                        ResolvedSubtitle.STATUS_DISABLED -> "未开启自动下载（可点击手动搜索）" to false
                        ResolvedSubtitle.STATUS_NOT_FOUND -> "未找到匹配的中文字幕" to true
                        ResolvedSubtitle.STATUS_AMBIGUOUS -> "无法匹配字幕（视频未关联番号或为分段文件）" to true
                        ResolvedSubtitle.STATUS_EXISTING -> "本地存在非 SRT 字幕（暂不支持直接渲染）" to true
                        ResolvedSubtitle.STATUS_UNSUPPORTED ->
                            resolved.errorMessage.ifBlank { "服务端不支持字幕接口（请升级 JavBoss 至 v2.1.6+）" } to true
                        ResolvedSubtitle.STATUS_LOCATION_NOT_FOUND ->
                            resolved.errorMessage.ifBlank { "视频位置不存在，无法匹配字幕" } to true
                        ResolvedSubtitle.STATUS_INVALID_RESPONSE ->
                            resolved.errorMessage.ifBlank { "服务端返回的字幕内容无效" } to true
                        else -> resolved.errorMessage.ifBlank { "暂无可用字幕" } to true
                    }
                    uiState = uiState.copy(
                        subtitleOffsetMs = offsetMs,
                        subtitleSavedTrack = savedTrack,
                        subtitleLoading = false,
                        subtitleIsError = isError,
                        subtitleStatusText = statusText,
                        subtitleToastMessage = if (manual) statusText else uiState.subtitleToastMessage,
                        subtitleToastVersion = if (manual) uiState.subtitleToastVersion + 1 else uiState.subtitleToastVersion,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (reqSeq != subtitleRequestSeq) return@launch
                val errorText = when (e) {
                    is AuthExpiredException -> "登录状态已失效，请重新登录"
                    is ApiException -> when (e.statusCode) {
                        502 -> "服务端获取字幕失败（请检查服务端网络/代理能否访问 SubtitleCat）"
                        else -> e.message?.takeIf { it.isNotBlank() } ?: "字幕请求失败（HTTP ${e.statusCode}）"
                    }
                    is SocketTimeoutException -> "搜索字幕超时（请检查服务端能否访问 SubtitleCat）"
                    is IOException -> "网络连接异常：${e.message ?: "请检查服务器连接"}"
                    else -> e.message?.takeIf { it.isNotBlank() } ?: "字幕加载失败"
                }
                uiState = uiState.copy(
                    subtitleLoading = false,
                    subtitleIsError = true,
                    subtitleStatusText = errorText,
                    subtitleToastMessage = if (manual) errorText else uiState.subtitleToastMessage,
                    subtitleToastVersion = if (manual) uiState.subtitleToastVersion + 1 else uiState.subtitleToastVersion,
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
