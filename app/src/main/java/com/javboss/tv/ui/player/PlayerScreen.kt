package com.javboss.tv.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.javboss.tv.data.EngineMode
import kotlinx.coroutines.delay

private const val SEEK_STEP_MS = 10_000L
private const val SEEK_MAX_STEP_MS = 30_000L
private const val CONTROLS_TIMEOUT_MS = 4_000L
private const val WATCH_TIME_FLUSH_INTERVAL_MS = 10_000L

/**
 * TV 统一播放页：一套自绘的遥控器控制层驱动 ExoPlayer 或 libVLC。
 * 适配 JavBoss v2.1.6+：支持 location_id 播放、观看时长会话上报、服务端字幕自动/手动获取与偏移调整。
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
                onSwitchToVlc = viewModel::switchToVlc,
                onEngineModeChange = viewModel::selectEngineMode,
                onPersistSubtitleEnabled = viewModel::persistSubtitleEnabled,
                onManualLoadSubtitle = { viewModel.loadServerSubtitle(manual = true) },
                onAdjustSubtitleOffset = viewModel::adjustSubtitleOffset,
                onResetSubtitleOffset = viewModel::resetSubtitleOffset,
                onAllSourcesFailed = { viewModel.failPlayback("所有播放源均播放失败") },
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
    onSwitchToVlc: (Long) -> Unit,
    onEngineModeChange: (EngineMode, Long) -> Unit,
    onPersistSubtitleEnabled: (Boolean) -> Unit,
    onManualLoadSubtitle: () -> Unit,
    onAdjustSubtitleOffset: (Long, PlayerEngine) -> Unit,
    onResetSubtitleOffset: (PlayerEngine) -> Unit,
    onAllSourcesFailed: () -> Unit,
    onBack: () -> Unit,
) {
    val urls = state.urls
    val engineMode = state.engineMode
    val activeEngine = state.activeEngine
    val autoFallback = engineMode == EngineMode.AUTO
    val startPositionMs = state.fallbackPositionMs

    val context = LocalContext.current
    val engine = remember(activeEngine) {
        if (activeEngine == EngineMode.VLC) VlcPlayerEngine(context) else ExoPlayerEngine(context, cookieHeader)
    }
    var surfaceReady by remember(activeEngine) { mutableStateOf(activeEngine != EngineMode.VLC) }
    var sourceIndex by remember(activeEngine) { mutableIntStateOf(0) }
    var resumePositionMs by remember(activeEngine) { mutableLongStateOf(startPositionMs) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0) }
    var durationMs by remember { mutableLongStateOf(0) }
    var subtitlesAvailable by remember { mutableStateOf(false) }
    var subtitlesEnabled by remember { mutableStateOf(state.subtitleEnabledDefault) }
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsVersion by remember { mutableIntStateOf(0) }
    var seekTargetMs by remember { mutableStateOf<Long?>(null) }
    var seekHintVersion by remember { mutableIntStateOf(0) }
    var settingsVisible by remember { mutableStateOf(false) }
    var appliedSubtitleVersion by remember(activeEngine) { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }

    DisposableEffect(activeEngine) {
        engine.onError = {
            onPlayingChanged(false)
            onFlushWatchTime()
            resumePositionMs = engine.positionMs
            if (sourceIndex + 1 < urls.size) sourceIndex += 1
            else if (autoFallback && activeEngine != EngineMode.VLC) onSwitchToVlc(engine.positionMs)
            else onAllSourcesFailed()
        }
        onDispose {
            onPlayingChanged(false)
            onFlushWatchTime()
            engine.release()
        }
    }

    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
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
        if (settingsVisible) settingsVisible = false
        else {
            onPlayingChanged(false)
            onFlushWatchTime()
            engine.stop()
            onBack()
        }
    }

    LaunchedEffect(urls, sourceIndex, activeEngine, surfaceReady) {
        if (surfaceReady && sourceIndex < urls.size) {
            val initialSub = state.externalSubtitle
            if (initialSub != null) appliedSubtitleVersion = state.subtitleVersion
            engine.play(
                url = if (activeEngine == EngineMode.VLC) proxyUrl(urls[sourceIndex]) else urls[sourceIndex],
                startPositionMs = resumePositionMs,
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
            if (playingNow && positionMs > 0) resumePositionMs = positionMs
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
    LaunchedEffect(controlsVersion, settingsVisible) {
        if (controlsVisible && !settingsVisible) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }
    // 等控制条从组合树移除后再请求焦点；同一帧请求会仍落到即将消失的按钮。
    LaunchedEffect(controlsVisible, settingsVisible) {
        if (!controlsVisible && !settingsVisible) {
            withFrameNanos { }
            runCatching { rootFocus.requestFocus() }
        }
    }
    // 以新的重复按键为准重置提示计时；松开遥控器约一秒后自动收起。
    LaunchedEffect(seekHintVersion) {
        if (seekTargetMs != null) {
            delay(900)
            seekTargetMs = null
        }
    }

    fun showControls() {
        controlsVisible = true
        controlsVersion += 1
    }
    fun togglePlayback() {
        engine.setPlaying(!isPlaying)
        showControls()
    }
    fun seekBy(direction: Long, repeat: Int) {
        val step = if (repeat == 0) SEEK_STEP_MS
        else (SEEK_STEP_MS + SEEK_STEP_MS / 2 * (repeat - 1)).coerceAtMost(SEEK_MAX_STEP_MS)
        val maximum = durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = ((seekTargetMs ?: positionMs) + direction * step).coerceIn(0, maximum)
        seekTargetMs = target
        seekHintVersion += 1
        engine.seekTo(target)
        showControls()
    }

    // 让 Activity 的 dispatchKeyEvent 处理 AndroidView 吞掉的遥控器事件。
    DisposableEffect(settingsVisible, isPlaying, positionMs, durationMs, seekTargetMs) {
        val handler: (android.view.KeyEvent) -> Boolean = { event ->
            if (settingsVisible || event.action != android.view.KeyEvent.ACTION_DOWN) {
                false
            } else when (event.keyCode) {
                android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                android.view.KeyEvent.KEYCODE_ENTER,
                android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> { togglePlayback(); true }
                android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { seekBy(-1, event.repeatCount); true }
                android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { seekBy(1, event.repeatCount); true }
                android.view.KeyEvent.KEYCODE_DPAD_UP,
                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { showControls(); true }
                android.view.KeyEvent.KEYCODE_MENU -> { settingsVisible = true; true }
                else -> false
            }
        }
        PlayerRemoteControls.handler = handler
        onDispose {
            if (PlayerRemoteControls.handler === handler) PlayerRemoteControls.handler = null
        }
    }

    Box(
        Modifier.fillMaxSize().focusRequester(rootFocus).focusablePlayerKeys(
            settingsOpen = settingsVisible,
            onTogglePlay = ::togglePlayback,
            onSeek = ::seekBy,
            onShowControls = ::showControls,
            onShowSettings = { settingsVisible = true },
        ),
    ) {
        key(activeEngine) {
            AndroidView(
                factory = { ctx ->
                    engine.createView(ctx).also { view ->
                        view.isFocusable = false
                        view.isFocusableInTouchMode = false
                        (view as? ViewGroup)?.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        if (activeEngine == EngineMode.VLC) findSurfaceView(view)?.holder?.addCallback(
                            object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) { surfaceReady = true }
                                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                                override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
                            }
                        )
                    }
                },
                modifier = Modifier.fillMaxSize().focusProperties { canFocus = false },
            )
        }
        if (isBuffering && !controlsVisible) Text("加载中…", modifier = Modifier.align(Alignment.Center))
        seekTargetMs?.let { target ->
            Box(
                Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 34.dp, vertical = 18.dp),
            ) {
                Text("${formatTime(target)} / ${formatTime(durationMs)}", style = MaterialTheme.typography.titleLarge)
            }
        }
        if (controlsVisible) TvControls(
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            activeEngine = activeEngine,
            onTogglePlay = { engine.setPlaying(!isPlaying); showControls() },
            onOpenSettings = { settingsVisible = true },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    if (settingsVisible) TvPlayerSettingsDialog(
        engineMode = engineMode,
        activeEngine = activeEngine,
        decoderStatus = engine.decoderStatus,
        videoCodec = state.videoCodec,
        audioCodec = state.audioCodec,
        subtitlesAvailable = subtitlesAvailable,
        subtitlesEnabled = subtitlesEnabled,
        subtitleStatusText = state.subtitleStatusText,
        subtitleLoading = state.subtitleLoading,
        subtitleOffsetMs = state.subtitleOffsetMs,
        onEngineModeChange = { mode -> settingsVisible = false; onEngineModeChange(mode, positionMs) },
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
    settingsOpen: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long, Int) -> Unit,
    onShowControls: () -> Unit,
    onShowSettings: () -> Unit,
): Modifier = onPreviewKeyEvent { event ->
    if (settingsOpen || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when (event.key) {
        ComposeKey.DirectionCenter, ComposeKey.Enter, ComposeKey.NumPadEnter -> { onTogglePlay(); true }
        ComposeKey.DirectionLeft -> { onSeek(-1, event.nativeKeyEvent.repeatCount); true }
        ComposeKey.DirectionRight -> { onSeek(1, event.nativeKeyEvent.repeatCount); true }
        ComposeKey.DirectionUp, ComposeKey.DirectionDown -> { onShowControls(); true }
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
    onTogglePlay: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.78f))) {
        Row(
            Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Button(onClick = onTogglePlay) { Text(if (isPlaying) "暂停" else "播放") }
            Text("${formatTime(positionMs)} / ${formatTime(durationMs)}", modifier = Modifier.weight(1f))
            Text(if (activeEngine == EngineMode.VLC) "libVLC" else "ExoPlayer")
            Button(onClick = onOpenSettings) { Text("播放设置") }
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
    subtitlesAvailable: Boolean,
    subtitlesEnabled: Boolean,
    subtitleStatusText: String,
    subtitleLoading: Boolean,
    subtitleOffsetMs: Long,
    onEngineModeChange: (EngineMode) -> Unit,
    onSubtitleChange: (Boolean) -> Unit,
    onManualLoadSubtitle: () -> Unit,
    onAdjustSubtitleOffset: (Long) -> Unit,
    onResetSubtitleOffset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val codecInfo = listOf(videoCodec, audioCodec).filter { it.isNotBlank() }.joinToString(" / ")
    val offsetSec = subtitleOffsetMs / 1000.0
    val offsetLabel = if (subtitleOffsetMs == 0L) "0.0s" else "%+.1fs".format(offsetSec)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.width(620.dp), shape = MaterialTheme.shapes.large) {
            Column(
                Modifier.background(Color.Black.copy(alpha = 0.94f)).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("播放设置", style = MaterialTheme.typography.titleLarge)
                EngineMode.entries.forEach { mode ->
                    val prefix = if (mode == engineMode) "✓ " else ""
                    Button(onClick = { onEngineModeChange(mode) }) {
                        Text("$prefix${mode.label}　${mode.description}")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onSubtitleChange(!subtitlesEnabled) },
                        enabled = subtitlesAvailable,
                    ) {
                        Text(if (subtitlesAvailable) "字幕：${if (subtitlesEnabled) "开启" else "关闭"}" else "无可用字幕")
                    }
                    Button(
                        onClick = onManualLoadSubtitle,
                        enabled = !subtitleLoading,
                    ) {
                        Text(if (subtitleLoading) "搜索中…" else "搜索/下载字幕")
                    }
                }
                if (subtitlesAvailable) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("字幕偏移：$offsetLabel")
                        Button(onClick = { onAdjustSubtitleOffset(-500L) }) { Text("-0.5s") }
                        Button(onClick = { onAdjustSubtitleOffset(500L) }) { Text("+0.5s") }
                        if (subtitleOffsetMs != 0L) {
                            Button(onClick = onResetSubtitleOffset) { Text("归零") }
                        }
                    }
                }
                if (subtitleStatusText.isNotBlank()) {
                    Text("字幕状态：$subtitleStatusText", style = MaterialTheme.typography.bodySmall)
                }
                Text("当前引擎：${if (activeEngine == EngineMode.VLC) "libVLC" else "ExoPlayer"} · $decoderStatus")
                if (codecInfo.isNotBlank()) {
                    Text("音视频编码：$codecInfo", style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = onDismiss) { Text("关闭") }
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
