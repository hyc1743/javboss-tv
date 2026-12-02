package com.javboss.tv.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key as ComposeKey
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.javboss.tv.data.EngineMode
import com.javboss.tv.data.HlsResolution
import com.javboss.tv.data.PlaybackSourceItem
import com.javboss.tv.ui.components.FilterChip
import kotlinx.coroutines.delay

private const val SEEK_STEP_MS = 10_000L
private const val SEEK_MAX_STEP_MS = 30_000L
private const val CONTROLS_TIMEOUT_MS = 6_000L
private const val WATCH_TIME_FLUSH_INTERVAL_MS = 10_000L

/**
 * TV / 投影统一播放页（针对极米 Z6X 极简蓝牙遥控器深度优化）：
 * - 全屏观影时：确认键=暂停/播放，左/右键=快退/快进，下键=呼出并聚焦控制栏，上键=直达播放设置（绕开极米 GMUI 拦截菜单键）
 * - 控制栏展开时：左/右/确认键正常操作控制栏按钮，返回键先收起控制栏
 * - 沉浸式全屏隐藏系统栏，保持纯黑背景降低投影暗室漏光
 */
@Composable
fun PlayerScreen(
    videoId: Long,
    locationId: Long = 0L,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = viewModel(),
) {
    val state = viewModel.uiState
    LaunchedEffect(videoId, locationId) { viewModel.load(videoId, locationId) }

    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        when {
            state.loading -> Text("加载播放源…")
            state.error != null -> Text("无法播放：${state.error}", color = MaterialTheme.colorScheme.error)
            else -> UnifiedTvPlayerStage(
                state = state,
                cookieHeader = viewModel.cookieHeader,
                proxyUrl = viewModel::proxyUrl,
                onPlayingChanged = viewModel::onPlayingStateChanged,
                onFlushWatchTime = viewModel::flushWatchTime,
                onPlaybackError = viewModel::handlePlaybackError,
                onSelectSource = viewModel::selectSource,
                onSelectHlsResolution = viewModel::selectHlsResolution,
                onEngineModeChange = viewModel::selectEngineMode,
                onPersistSubtitleEnabled = viewModel::persistSubtitleEnabled,
                onManualLoadSubtitle = { viewModel.loadServerSubtitle(manual = true) },
                onAdjustSubtitleOffset = viewModel::adjustSubtitleOffset,
                onResetSubtitleOffset = viewModel::resetSubtitleOffset,
                onBack = onBack,
            )
        }
    }
}

@Composable
private fun UnifiedTvPlayerStage(
    state: PlayerUiState,
    cookieHeader: String,
    proxyUrl: (String) -> String,
    onPlayingChanged: (Boolean) -> Unit,
    onFlushWatchTime: () -> Unit,
    onPlaybackError: (Long) -> Unit,
    onSelectSource: (Int, Long) -> Unit,
    onSelectHlsResolution: (HlsResolution, Long) -> Unit,
    onEngineModeChange: (EngineMode, Long) -> Unit,
    onPersistSubtitleEnabled: (Boolean) -> Unit,
    onManualLoadSubtitle: () -> Unit,
    onAdjustSubtitleOffset: (Long, PlayerEngine) -> Unit,
    onResetSubtitleOffset: (PlayerEngine) -> Unit,
    onBack: () -> Unit,
) {
    val activeEngine = state.activeEngine
    val playUrl = state.activePlayUrl

    val context = LocalContext.current
    val engine = remember(activeEngine) {
        if (activeEngine == EngineMode.VLC) VlcPlayerEngine(context) else ExoPlayerEngine(context, cookieHeader)
    }
    var surfaceReady by remember(activeEngine) { mutableStateOf(activeEngine != EngineMode.VLC) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0) }
    var durationMs by remember { mutableLongStateOf(0) }
    var subtitlesAvailable by remember { mutableStateOf(false) }
    var subtitlesEnabled by remember { mutableStateOf(state.subtitleEnabledDefault) }
    var controlsVisible by remember { mutableStateOf(false) }
    var controlsVersion by remember { mutableIntStateOf(0) }
    var seekTargetMs by remember { mutableStateOf<Long?>(null) }
    var seekHintVersion by remember { mutableIntStateOf(0) }
    var centerToast by remember { mutableStateOf<String?>(null) }
    var centerToastVersion by remember { mutableIntStateOf(0) }
    var subtitleBanner by remember { mutableStateOf<String?>(null) }
    var settingsVisible by remember { mutableStateOf(false) }
    var appliedSubtitleVersion by remember(activeEngine) { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }
    val controlsFocus = remember { FocusRequester() }

    DisposableEffect(activeEngine) {
        engine.onError = {
            onPlayingChanged(false)
            onFlushWatchTime()
            onPlaybackError(engine.positionMs)
        }
        onDispose {
            onPlayingChanged(false)
            onFlushWatchTime()
            engine.release()
        }
    }

    // 沉浸式全屏 + 屏幕常亮，隐藏极米 GMUI 状态栏/导航栏
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                engine.setPlaying(false)
                onPlayingChanged(false)
                onFlushWatchTime()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    BackHandler {
        when {
            settingsVisible -> settingsVisible = false
            controlsVisible -> controlsVisible = false
            else -> {
                onPlayingChanged(false)
                onFlushWatchTime()
                engine.stop()
                onBack()
            }
        }
    }

    LaunchedEffect(playUrl, state.playbackGeneration, activeEngine, surfaceReady) {
        if (surfaceReady && !playUrl.isNullOrBlank()) {
            val initialSub = state.externalSubtitle
            if (initialSub != null) appliedSubtitleVersion = state.subtitleVersion
            engine.play(
                url = if (activeEngine == EngineMode.VLC) proxyUrl(playUrl) else playUrl,
                startPositionMs = state.fallbackPositionMs,
                externalSubtitle = initialSub,
                subtitlesEnabled = state.subtitleEnabledDefault,
            )
        }
    }

    // 异步服务端字幕到达或偏移刷新后附加到当前引擎
    LaunchedEffect(state.subtitleVersion, activeEngine, surfaceReady) {
        val sub = state.externalSubtitle
        if (surfaceReady && sub != null && state.subtitleVersion != appliedSubtitleVersion) {
            appliedSubtitleVersion = state.subtitleVersion
            engine.attachExternalSubtitle(sub, state.subtitleEnabledDefault)
        }
    }

    // 播放状态轮询 + 观看时长同步
    LaunchedEffect(activeEngine) {
        var lastPlaying = false
        while (true) {
            val playingNow = engine.isPlaying
            isPlaying = playingNow
            isBuffering = engine.isBuffering
            positionMs = engine.positionMs
            durationMs = engine.durationMs
            subtitlesAvailable = engine.subtitlesAvailable
            subtitlesEnabled = engine.subtitlesEnabled
            if (playingNow != lastPlaying) {
                onPlayingChanged(playingNow)
                if (!playingNow) onFlushWatchTime()
                lastPlaying = playingNow
            }
            delay(500)
        }
    }

    // 启动时立即建会话（基线从 0 开始），随后每 10 秒定期上报观看时长检查点
    LaunchedEffect(activeEngine) {
        onFlushWatchTime()
        while (true) {
            delay(WATCH_TIME_FLUSH_INTERVAL_MS)
            onFlushWatchTime()
        }
    }

    LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }
    LaunchedEffect(controlsVersion, controlsVisible, settingsVisible) {
        if (controlsVisible && !settingsVisible) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }
    // 控制栏出现时自动把遥控器焦点移到控制栏；收起后交回根视图
    LaunchedEffect(controlsVisible, settingsVisible) {
        if (settingsVisible) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        if (controlsVisible) {
            runCatching { controlsFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }
    LaunchedEffect(seekHintVersion) {
        if (seekTargetMs != null) {
            delay(900)
            seekTargetMs = null
        }
    }
    LaunchedEffect(centerToastVersion) {
        if (centerToast != null) {
            delay(1_100)
            centerToast = null
        }
    }
    // 顶部字幕状态提示条：手动搜索时持续展示，结果或失败提示停留 3.8 秒便于百寸投影阅读
    LaunchedEffect(state.subtitleToastVersion, state.subtitleLoading) {
        val msg = state.subtitleToastMessage
        if (state.subtitleToastVersion > 0 && !msg.isNullOrBlank()) {
            subtitleBanner = msg
            if (!state.subtitleLoading) {
                delay(3_800)
                if (subtitleBanner == msg) subtitleBanner = null
            }
        }
    }

    fun keepControlsAlive() {
        controlsVisible = true
        controlsVersion += 1
    }
    fun showToast(message: String) {
        centerToast = message
        centerToastVersion += 1
    }
    fun togglePlayback(showHudOnly: Boolean = false) {
        val next = !isPlaying
        engine.setPlaying(next)
        if (showHudOnly) showToast(if (next) "▶ 继续播放" else "⏸ 已暂停")
        else keepControlsAlive()
    }
    fun seekBy(direction: Long, repeat: Int) {
        val step = if (repeat == 0) SEEK_STEP_MS
        else (SEEK_STEP_MS + SEEK_STEP_MS / 2 * (repeat - 1)).coerceAtMost(SEEK_MAX_STEP_MS)
        val maximum = durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = ((seekTargetMs ?: positionMs) + direction * step).coerceIn(0, maximum)
        seekTargetMs = target
        seekHintVersion += 1
        engine.seekTo(target)
    }
    fun openSettings() {
        controlsVisible = false
        settingsVisible = true
    }

    // 仅在控制栏与设置弹窗均关闭时截获方向/确认键；
    // 控制栏展开后让 Compose 焦点系统接管左右/确认键，使遥控器可以顺畅点击控制栏按钮！
    DisposableEffect(settingsVisible, controlsVisible, isPlaying, positionMs, durationMs, seekTargetMs) {
        val handler: (KeyEvent) -> Boolean = { event ->
            if (settingsVisible || event.action != KeyEvent.ACTION_DOWN) {
                false
            } else if (controlsVisible) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP -> { controlsVisible = false; true }
                    KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { openSettings(); true }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { togglePlayback(); true }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        // 刷新自动隐藏倒计时，但放行事件给控制栏焦点导航
                        controlsVersion += 1
                        false
                    }
                    else -> false
                }
            } else {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { togglePlayback(showHudOnly = true); true }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> { engine.setPlaying(true); showToast("▶ 继续播放"); true }
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> { engine.setPlaying(false); showToast("⏸ 已暂停"); true }
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-1, event.repeatCount); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(1, event.repeatCount); true }
                    // 极米 Z6X 菜单键常被 GMUI 拦截，提供「上键直达设置 + 下键呼出控制栏」
                    KeyEvent.KEYCODE_DPAD_UP -> { openSettings(); true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { keepControlsAlive(); true }
                    KeyEvent.KEYCODE_MENU,
                    KeyEvent.KEYCODE_INFO -> { openSettings(); true }
                    else -> false
                }
            }
        }
        PlayerRemoteControls.handler = handler
        onDispose {
            if (PlayerRemoteControls.handler === handler) PlayerRemoteControls.handler = null
        }
    }

    Box(
        Modifier.fillMaxSize().focusRequester(rootFocus).focusablePlayerKeys(
            interceptKeys = !settingsVisible && !controlsVisible,
            onTogglePlay = { togglePlayback(showHudOnly = true) },
            onSeek = ::seekBy,
            onOpenControls = ::keepControlsAlive,
            onShowSettings = ::openSettings,
        ),
    ) {
        key(activeEngine) {
            AndroidView(
                factory = { ctx ->
                    engine.createView(ctx).also { view ->
                        view.isFocusable = false
                        view.isFocusableInTouchMode = false
                        (view as? ViewGroup)?.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        if (activeEngine == EngineMode.VLC) {
                            val videoSurface = view.findViewById<SurfaceView>(org.videolan.R.id.surface_video)
                                ?: findSurfaceView(view)
                            if (videoSurface?.holder?.surface?.isValid == true) {
                                surfaceReady = true
                            }
                            videoSurface?.holder?.addCallback(
                                object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) { surfaceReady = true }
                                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                                    override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
                                }
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxSize().focusProperties { canFocus = false },
            )
        }
        if (isBuffering && !controlsVisible) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text("缓冲中…", style = MaterialTheme.typography.titleMedium)
            }
        }
        seekTargetMs?.let { target ->
            Box(
                Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 36.dp, vertical = 18.dp),
            ) {
                Text("${formatTime(target)} / ${formatTime(durationMs)}", style = MaterialTheme.typography.titleLarge)
            }
        } ?: centerToast?.let { toast ->
            Box(
                Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 30.dp, vertical = 14.dp),
            ) {
                Text(toast, style = MaterialTheme.typography.titleLarge)
            }
        }
        subtitleBanner?.takeIf { !settingsVisible }?.let { banner ->
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 28.dp, start = 48.dp, end = 48.dp)
                    .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text(
                    text = banner,
                    style = MaterialTheme.typography.titleSmall,
                    color = when {
                        state.subtitleLoading -> Color.White
                        state.subtitleIsError -> Color(0xFFFF9E99)
                        else -> Color(0xFFA5F0BE)
                    },
                )
            }
        }
        if (controlsVisible) TvControls(
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            activeEngine = activeEngine,
            sourceBadge = state.activeSourceBadge,
            subtitlesAvailable = subtitlesAvailable,
            subtitlesEnabled = subtitlesEnabled,
            subtitleLoading = state.subtitleLoading,
            subtitleStatusText = state.subtitleStatusText,
            subtitleIsError = state.subtitleIsError,
            primaryButtonFocus = controlsFocus,
            onTogglePlay = { togglePlayback(showHudOnly = false) },
            onToggleSubtitle = {
                if (subtitlesAvailable) {
                    val next = !subtitlesEnabled
                    engine.setSubtitlesEnabled(next)
                    onPersistSubtitleEnabled(next)
                    keepControlsAlive()
                } else {
                    if (!state.subtitleLoading) onManualLoadSubtitle()
                    keepControlsAlive()
                }
            },
            onOpenSettings = ::openSettings,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    if (settingsVisible) TvPlayerSettingsDialog(
        engineMode = state.engineMode,
        activeEngine = activeEngine,
        decoderStatus = engine.decoderStatus,
        videoCodec = state.videoCodec,
        audioCodec = state.audioCodec,
        sources = state.sources,
        selectedSourceIndex = state.selectedSourceIndex,
        hlsResolution = state.hlsResolution,
        subtitlesAvailable = subtitlesAvailable,
        subtitlesEnabled = subtitlesEnabled,
        subtitleStatusText = state.subtitleStatusText,
        subtitleLoading = state.subtitleLoading,
        subtitleIsError = state.subtitleIsError,
        subtitleOffsetMs = state.subtitleOffsetMs,
        onEngineModeChange = { mode -> settingsVisible = false; onEngineModeChange(mode, positionMs) },
        onSelectSource = { idx -> settingsVisible = false; onSelectSource(idx, positionMs) },
        onSelectHlsResolution = { res -> settingsVisible = false; onSelectHlsResolution(res, positionMs) },
        onSubtitleChange = { enabled ->
            engine.setSubtitlesEnabled(enabled)
            onPersistSubtitleEnabled(enabled)
        },
        onManualLoadSubtitle = onManualLoadSubtitle,
        onAdjustSubtitleOffset = { delta -> onAdjustSubtitleOffset(delta, engine) },
        onResetSubtitleOffset = { onResetSubtitleOffset(engine) },
        onDismiss = { settingsVisible = false; runCatching { rootFocus.requestFocus() } },
    )
}

private fun Modifier.focusablePlayerKeys(
    interceptKeys: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long, Int) -> Unit,
    onOpenControls: () -> Unit,
    onShowSettings: () -> Unit,
): Modifier = onPreviewKeyEvent { event ->
    if (!interceptKeys || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when (event.key) {
        ComposeKey.DirectionCenter, ComposeKey.Enter, ComposeKey.NumPadEnter -> { onTogglePlay(); true }
        ComposeKey.DirectionLeft -> { onSeek(-1, event.nativeKeyEvent.repeatCount); true }
        ComposeKey.DirectionRight -> { onSeek(1, event.nativeKeyEvent.repeatCount); true }
        ComposeKey.DirectionUp -> { onShowSettings(); true }
        ComposeKey.DirectionDown -> { onOpenControls(); true }
        ComposeKey.Menu -> { onShowSettings(); true }
        else -> false
    }
}

@Composable
private fun TvControls(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    activeEngine: EngineMode,
    sourceBadge: String,
    subtitlesAvailable: Boolean,
    subtitlesEnabled: Boolean,
    subtitleLoading: Boolean,
    subtitleStatusText: String,
    subtitleIsError: Boolean,
    primaryButtonFocus: FocusRequester,
    onTogglePlay: () -> Unit,
    onToggleSubtitle: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier,
) {
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    Box(
        modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.84f))
            .padding(horizontal = 44.dp, vertical = 18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 简洁高对比进度条（投影大屏远看清晰）
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress)
                        .background(Color(0xFFE94560)),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Button(
                    onClick = onTogglePlay,
                    modifier = Modifier.focusRequester(primaryButtonFocus),
                ) {
                    Text(if (isPlaying) "暂停" else "播放")
                }
                Text(
                    "${formatTime(positionMs)} / ${formatTime(durationMs)}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                val engineTag = if (activeEngine == EngineMode.VLC) "libVLC" else "ExoPlayer"
                Text(
                    listOf(sourceBadge, engineTag).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                )
                Button(onClick = onToggleSubtitle) {
                    Text(
                        when {
                            subtitleLoading -> "搜索中…"
                            !subtitlesAvailable -> "搜字幕"
                            subtitlesEnabled -> "字幕：开"
                            else -> "字幕：关"
                        }
                    )
                }
                Button(onClick = onOpenSettings) { Text("播放设置") }
            }
            if (subtitleStatusText.isNotBlank()) {
                Text(
                    "字幕状态：$subtitleStatusText",
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        subtitleLoading -> Color.White
                        subtitleIsError -> Color(0xFFFF9E99)
                        subtitleStatusText.startsWith("已加载") -> Color(0xFFA5F0BE)
                        else -> Color.White.copy(alpha = 0.78f)
                    },
                )
            }
            Text(
                "遥控器提示：↑ 直达设置 · ↓ 控制栏 · ←/→ 快进退 · 确认 播放/暂停 · 返回 收起/退出",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.52f),
            )
        }
    }
}

@Composable
private fun TvPlayerSettingsDialog(
    engineMode: EngineMode,
    activeEngine: EngineMode,
    decoderStatus: String,
    videoCodec: String,
    audioCodec: String,
    sources: List<PlaybackSourceItem>,
    selectedSourceIndex: Int,
    hlsResolution: HlsResolution,
    subtitlesAvailable: Boolean,
    subtitlesEnabled: Boolean,
    subtitleStatusText: String,
    subtitleLoading: Boolean,
    subtitleIsError: Boolean,
    subtitleOffsetMs: Long,
    onEngineModeChange: (EngineMode) -> Unit,
    onSelectSource: (Int) -> Unit,
    onSelectHlsResolution: (HlsResolution) -> Unit,
    onSubtitleChange: (Boolean) -> Unit,
    onManualLoadSubtitle: () -> Unit,
    onAdjustSubtitleOffset: (Long) -> Unit,
    onResetSubtitleOffset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val codecInfo = listOf(videoCodec, audioCodec).filter { it.isNotBlank() }.joinToString(" / ")
    val offsetSec = subtitleOffsetMs / 1000.0
    val offsetLabel = if (subtitleOffsetMs == 0L) "0.0s" else "%+.1fs".format(offsetSec)
    val initialFocus = remember { FocusRequester() }
    val firstSection = when {
        sources.size > 1 -> 0
        sources.any { it.isHls } -> 1
        else -> 2
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { initialFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.width(680.dp).heightIn(max = 620.dp), shape = MaterialTheme.shapes.large) {
            Column(
                Modifier
                    .background(Color(0xF212121A))
                    .padding(28.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("播放设置", style = MaterialTheme.typography.titleLarge)

                // 播放源（直连 / HLS 转码）
                if (sources.size > 1) {
                    Text("播放源（花屏/卡顿时可手动切换）", style = MaterialTheme.typography.labelLarge, color = Color(0xFFB8B8C8))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        sources.forEachIndexed { idx, src ->
                            FilterChip(
                                text = src.label,
                                selected = idx == selectedSourceIndex,
                                onClick = { onSelectSource(idx) },
                                modifier = if (firstSection == 0 && idx == 0) Modifier.focusRequester(initialFocus) else Modifier,
                            )
                        }
                    }
                }

                // HLS 转码清晰度（匹配极米 Z6X 原生 1080P）
                if (sources.any { it.isHls }) {
                    Text("HLS 转码清晰度", style = MaterialTheme.typography.labelLarge, color = Color(0xFFB8B8C8))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HlsResolution.entries.forEachIndexed { idx, res ->
                            FilterChip(
                                text = res.label,
                                selected = res == hlsResolution,
                                onClick = { onSelectHlsResolution(res) },
                                modifier = if (firstSection == 1 && idx == 0) Modifier.focusRequester(initialFocus) else Modifier,
                            )
                        }
                    }
                }

                // 解码引擎
                Text("解码引擎", style = MaterialTheme.typography.labelLarge, color = Color(0xFFB8B8C8))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EngineMode.entries.forEachIndexed { idx, mode ->
                        FilterChip(
                            text = mode.label,
                            selected = mode == engineMode,
                            onClick = { onEngineModeChange(mode) },
                            modifier = if (firstSection == 2 && idx == 0) Modifier.focusRequester(initialFocus) else Modifier,
                        )
                    }
                }

                // 字幕控制：搜索/下载放在最左侧且始终保持可聚焦，避免遥控器向下跳过或点击后失焦
                Text("字幕", style = MaterialTheme.typography.labelLarge, color = Color(0xFFB8B8C8))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        text = if (subtitleLoading) "正在搜索字幕…" else "搜索/下载字幕",
                        selected = subtitleLoading,
                        onClick = { if (!subtitleLoading) onManualLoadSubtitle() },
                    )
                    if (subtitlesAvailable) {
                        FilterChip(
                            text = if (subtitlesEnabled) "字幕：开启" else "字幕：关闭",
                            selected = subtitlesEnabled,
                            onClick = { onSubtitleChange(!subtitlesEnabled) },
                        )
                    }
                }
                if (subtitlesAvailable) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("字幕偏移：$offsetLabel", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD8D8E6))
                        FilterChip(text = "-0.5s", selected = false, onClick = { onAdjustSubtitleOffset(-500L) })
                        FilterChip(text = "+0.5s", selected = false, onClick = { onAdjustSubtitleOffset(500L) })
                        if (subtitleOffsetMs != 0L) {
                            FilterChip(text = "归零", selected = false, onClick = onResetSubtitleOffset)
                        }
                    }
                }
                if (subtitleStatusText.isNotBlank()) {
                    Text(
                        "字幕状态：$subtitleStatusText",
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            subtitleLoading -> Color.White
                            subtitleIsError -> Color(0xFFFF9E99)
                            subtitleStatusText.startsWith("已加载") -> Color(0xFFA5F0BE)
                            else -> Color(0xFFB8B8C8)
                        },
                    )
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    "当前引擎：${if (activeEngine == EngineMode.VLC) "libVLC" else "ExoPlayer"} · $decoderStatus" +
                        if (codecInfo.isNotBlank()) " · 编码：$codecInfo" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB8B8C8),
                )
                FilterChip(text = "关闭设置", selected = false, onClick = onDismiss)
            }
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    if (milliseconds <= 0) return "0:00"
    val seconds = milliseconds / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, (seconds / 60) % 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun findSurfaceView(view: View): SurfaceView? = when (view) {
    is SurfaceView -> view
    is ViewGroup -> (0 until view.childCount).asSequence().mapNotNull { findSurfaceView(view.getChildAt(it)) }.firstOrNull()
    else -> null
}
