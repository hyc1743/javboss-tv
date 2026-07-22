package com.javboss.tv.ui.home

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.javboss.tv.JavBossApp
import com.javboss.tv.data.api.AuthExpiredException
import com.javboss.tv.data.api.dto.VideoDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class HomeUiState(
    val videos: List<VideoDto> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val search: String = "",
    val error: String? = null,
    val sessionExpired: Boolean = false,
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as JavBossApp).container

    var uiState by mutableStateOf(HomeUiState())
        private set

    /** 点开详情时记录卡片下标，返回后把焦点恢复到这张卡片上 */
    var pendingFocusIndex by mutableIntStateOf(-1)

    private var searchJob: Job? = null

    init {
        refresh()
    }

    private suspend fun fetch(limit: Int, offset: Int, search: String) =
        container.videoRepository.listVideos(limit = limit, offset = offset, search = search)

    fun refresh() {
        viewModelScope.launch {
            uiState = uiState.copy(loading = true, error = null)
            try {
                val res = fetch(PAGE_SIZE, 0, uiState.search)
                uiState = uiState.copy(
                    videos = res.items,
                    total = res.total,
                    loading = false,
                    endReached = res.items.size >= res.total,
                )
            } catch (e: AuthExpiredException) {
                uiState = uiState.copy(loading = false, sessionExpired = true)
            } catch (e: Exception) {
                uiState = uiState.copy(loading = false, error = e.message ?: "加载失败")
            }
        }
    }

    fun loadMore() {
        val s = uiState
        if (s.loading || s.loadingMore || s.endReached) return
        viewModelScope.launch {
            uiState = uiState.copy(loadingMore = true)
            try {
                val res = fetch(PAGE_SIZE, s.videos.size, s.search)
                // 服务端排序键不稳定时跨页可能返回重复 id，合并时按 id 去重
                val merged = (s.videos + res.items).distinctBy { it.id }
                uiState = uiState.copy(
                    videos = merged,
                    total = res.total,
                    loadingMore = false,
                    endReached = merged.size >= res.total || res.items.isEmpty(),
                )
            } catch (e: AuthExpiredException) {
                uiState = uiState.copy(loadingMore = false, sessionExpired = true)
            } catch (e: Exception) {
                uiState = uiState.copy(loadingMore = false, error = e.message ?: "加载失败")
            }
        }
    }

    /** 搜索防抖：停止输入 400ms 后触发 */
    fun onSearchChange(value: String) {
        uiState = uiState.copy(search = value)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(400)
            refresh()
        }
    }

    fun thumbnailUrl(videoId: Long): String =
        container.apiClient.videoThumbnailUrl(videoId)

    companion object {
        const val PAGE_SIZE = 24
    }
}
