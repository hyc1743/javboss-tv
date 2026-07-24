package com.javboss.tv.ui.player

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.javboss.tv.JavBossApp
import com.javboss.tv.data.EngineMode
import kotlinx.coroutines.launch

data class PlayerUiState(
    val urls: List<String> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val engineMode: EngineMode = EngineMode.AUTO,
    val activeEngine: EngineMode = EngineMode.EXO,
    val fallbackPositionMs: Long = 0,
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as JavBossApp).container

    var uiState by mutableStateOf(PlayerUiState())
        private set

    val cookieHeader: String get() = container.cookieJar.cookieHeader()

    fun load(videoId: Long) {
        viewModelScope.launch {
            try {
                val urls = container.videoRepository.resolvePlayUrls(videoId)
                if (urls.isEmpty()) {
                    uiState = PlayerUiState(loading = false, error = "没有可用的播放源")
                } else {
                    val mode = container.settings.engineMode
                    uiState = PlayerUiState(
                        urls = urls,
                        loading = false,
                        engineMode = mode,
                        activeEngine = if (mode == EngineMode.VLC) EngineMode.VLC else EngineMode.EXO,
                    )
                    container.videoRepository.reportPlay(videoId)
                }
            } catch (e: Exception) {
                uiState = PlayerUiState(loading = false, error = e.message ?: "获取播放源失败")
            }
        }
    }

    fun switchToVlc(startPositionMs: Long) {
        uiState = uiState.copy(activeEngine = EngineMode.VLC, fallbackPositionMs = startPositionMs)
    }

    fun selectEngineMode(mode: EngineMode, positionMs: Long) {
        viewModelScope.launch { container.settings.saveEngineMode(mode) }
        uiState = uiState.copy(
            engineMode = mode,
            activeEngine = if (mode == EngineMode.VLC) EngineMode.VLC else EngineMode.EXO,
            fallbackPositionMs = positionMs,
        )
    }

    fun proxyUrl(url: String): String = container.authProxy.proxyUrl(url)

    fun failPlayback(message: String) { uiState = uiState.copy(error = message) }
}
