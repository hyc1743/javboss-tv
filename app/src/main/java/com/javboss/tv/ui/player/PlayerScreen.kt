package com.javboss.tv.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private const val SEEK_STEP_MS = 10_000L
private const val SEEK_MAX_STEP_MS = 30_000L
private const val CONTROLLER_TIMEOUT_MS = 10_000

/**
 * 播放页（遥控器交互设计）：
 * - 焦点默认在 Compose 层：确认键=播放/暂停，左/右=快退快进 10s，
 *   任意 D-pad 键唤起控制条并把焦点移交给 PlayerView（可操作控制条按钮）
 * - 控制条自动隐藏后，焦点回到 Compose 层
 * - 返回键：控制条显示时先收控制条，再按一次才退出
 * - 播放期间 KEEP_SCREEN_ON 防电视休眠
 *
 * 播放源：优先服务端 preferred 源（direct 直流），报错自动 fallback 到下一个源（HLS）。
 * 视频流请求带登录 Cookie（DefaultHttpDataSource 请求头）。
 */
@Composable
fun PlayerScreen(
    videoId: Long,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state = viewModel.uiState

    LaunchedEffect(videoId) { viewModel.load(videoId) }

    // 当前尝试的播放源下标
    var sourceIndex by remember { mutableIntStateOf(0) }

    val player = remember {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(
                mapOf("Cookie" to viewModel.cookieHeader)
            )
            .setUserAgent("JavBossTV/0.1")
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(httpFactory))
            .build()
    }

    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    var controllerVisible by remember { mutableStateOf(false) }
    val boxFocusRequester = remember { FocusRequester() }

    // 进入播放页：Compose 层持焦（才能收到遥控器按键）
    LaunchedEffect(state.loading) {
        if (!state.loading && state.error == null) {
            runCatching { boxFocusRequester.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        onDispose { player.release() }
    }

    // App 退到后台立刻暂停（播放器不保留后台播放能力）
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 播放期间保持屏幕常亮
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // 返回键：控制条显示时先收控制条，再按一次才退出
    BackHandler {
        val pv = playerView
        if (pv != null && controllerVisible) {
            pv.hideController()
            runCatching { boxFocusRequester.requestFocus() }
        } else {
            player.stop()
            onBack()
        }
    }

    // 播放源就绪后设置给播放器
    LaunchedEffect(state.urls, sourceIndex) {
        if (state.urls.isNotEmpty() && sourceIndex < state.urls.size) {
            player.setMediaItem(MediaItem.fromUri(state.urls[sourceIndex]))
            player.prepare()
            player.playWhenReady = true
        }
    }

    // 出错时 fallback 到下一个源
    LaunchedEffect(state.urls) {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (sourceIndex + 1 < state.urls.size) {
                    sourceIndex += 1
                }
            }
        })
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(boxFocusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val pv = playerView
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (player.isPlaying) player.pause() else player.play()
                        pv?.showController()
                        pv?.requestFocus()
                        true
                    }
                    Key.DirectionLeft, Key.DirectionRight -> {
                        // 长按加速：repeatCount 随长按递增，步长从 10s 逐步涨到 30s/次
                        val repeat = event.nativeKeyEvent.repeatCount
                        val dir = if (event.key == Key.DirectionLeft) -1L else 1L
                        val stepMs = if (repeat == 0) SEEK_STEP_MS
                        else (SEEK_STEP_MS / 2 * repeat).coerceAtMost(SEEK_MAX_STEP_MS)
                        val target = player.currentPosition + dir * stepMs
                        val max = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                        player.seekTo(target.coerceIn(0, max))
                        pv?.showController()
                        true
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        // 唤起控制条并移交焦点，让用户操作控制条按钮
                        pv?.showController()
                        pv?.requestFocus()
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state.loading -> Text("加载播放源…", style = MaterialTheme.typography.bodyLarge)
            state.error != null -> Text(
                "无法播放：${state.error}",
                color = MaterialTheme.colorScheme.error,
            )
            else -> AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = true
                        controllerShowTimeoutMs = CONTROLLER_TIMEOUT_MS
                        this.player = player
                        // 控制条显示状态同步 + 自动隐藏后焦点回到 Compose 层
                        setControllerVisibilityListener(
                            PlayerView.ControllerVisibilityListener { visibility ->
                                controllerVisible = visibility == android.view.View.VISIBLE
                                if (!controllerVisible) {
                                    runCatching { boxFocusRequester.requestFocus() }
                                }
                            },
                        )
                        playerView = this
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
