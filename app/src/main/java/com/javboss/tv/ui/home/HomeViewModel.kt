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
import com.javboss.tv.data.api.dto.TagCategoryDto
import com.javboss.tv.data.api.dto.TagDto
import com.javboss.tv.data.api.dto.VideoDirectoryDto
import com.javboss.tv.data.api.dto.VideoDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** 与网页版一致的视频排序选项（见 web/src/constants/video.js） */
enum class VideoSort(
    val label: String,
    val ascValue: String,
    val descValue: String,
    val ascLabel: String,
    val descLabel: String,
    val defaultAsc: Boolean,
) {
    RECENT("加入时间", "recent_asc", "recent", "远→近", "近→远", false),
    FILENAME("文件名", "filename", "filename_desc", "A→Z", "Z→A", true),
    DURATION("时长", "duration_asc", "duration", "短→长", "长→短", false),
    WATCHED("观看时长", "watched_asc", "watched", "短→长", "长→短", false),
}

data class HomeUiState(
    val videos: List<VideoDto> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val search: String = "",
    val sort: VideoSort = VideoSort.RECENT,
    val sortAsc: Boolean = false,
    val random: Boolean = false,
    val seed: Long? = null,
    val hideJav: Boolean = false,
    val selectedTags: Set<String> = emptySet(),
    val directoryId: Long? = null,
    val subdirectory: String = "",
    val videoTags: List<TagDto> = emptyList(),
    val videoTagCategories: List<TagCategoryDto> = emptyList(),
    val directories: List<VideoDirectoryDto> = emptyList(),
    val directoryPaths: Map<String, String> = emptyMap(),
    val error: String? = null,
    val sessionExpired: Boolean = false,
) {
    val sortValue: String get() = if (sortAsc) sort.ascValue else sort.descValue

    val directoryLabel: String
        get() {
            val id = directoryId ?: return ""
            val rootName = directoryPaths[id.toString()]
                ?.trimEnd('/', '\\')
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.ifBlank { "目录 #$id" }
                ?: "目录 #$id"
            return if (subdirectory.isBlank()) rootName else "$rootName / $subdirectory"
        }
}

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as JavBossApp).container

    var uiState by mutableStateOf(HomeUiState())
        private set

    /** 点开详情时记录卡片下标，返回后把焦点恢复到这张卡片上 */
    var pendingFocusIndex by mutableIntStateOf(-1)

    private var searchJob: Job? = null

    init {
        loadFilterMetadata()
        refresh()
    }

    private fun loadFilterMetadata() {
        viewModelScope.launch {
            runCatching { container.videoRepository.listVideoTags(hideJav = uiState.hideJav) }
                .onSuccess { uiState = uiState.copy(videoTags = it) }
            runCatching { container.videoRepository.listVideoTagCategories() }
                .onSuccess { uiState = uiState.copy(videoTagCategories = it) }
            runCatching { container.videoRepository.listVideoDirectories() }
                .onSuccess {
                    uiState = uiState.copy(
                        directories = it.items,
                        directoryPaths = it.directoryPaths,
                    )
                }
        }
    }

    private suspend fun fetch(limit: Int, offset: Int) = uiState.let { s ->
        container.videoRepository.listVideos(
            limit = limit,
            offset = offset,
            tags = s.selectedTags.toList(),
            search = s.search,
            sort = if (s.random) "random" else s.sortValue,
            seed = if (s.random) s.seed else null,
            hideJav = s.hideJav,
            directoryId = s.directoryId,
            subdirectory = s.subdirectory,
        )
    }

    fun refresh() {
        viewModelScope.launch {
            uiState = uiState.copy(loading = true, error = null)
            try {
                val res = fetch(PAGE_SIZE, 0)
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
                val res = fetch(PAGE_SIZE, s.videos.size)
                // 按 location_id（无则按 id）去重，兼容同视频多路径副本
                val merged = (s.videos + res.items).distinctBy { it.uniqueKey }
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

    fun setSort(sort: VideoSort, asc: Boolean) {
        uiState = uiState.copy(sort = sort, sortAsc = asc, random = false, seed = null)
        refresh()
    }

    fun toggleRandom() {
        uiState = if (uiState.random) {
            uiState.copy(random = false, seed = null)
        } else {
            uiState.copy(random = true, seed = Random.nextLong(1, Long.MAX_VALUE))
        }
        refresh()
    }

    fun toggleHideJav() {
        val next = !uiState.hideJav
        uiState = uiState.copy(hideJav = next)
        viewModelScope.launch {
            runCatching { container.videoRepository.listVideoTags(hideJav = next) }
                .onSuccess { uiState = uiState.copy(videoTags = it) }
        }
        refresh()
    }

    fun toggleTag(tagName: String) {
        val next = if (tagName in uiState.selectedTags) uiState.selectedTags - tagName else uiState.selectedTags + tagName
        uiState = uiState.copy(selectedTags = next)
        refresh()
    }

    fun clearTags() {
        uiState = uiState.copy(selectedTags = emptySet())
        refresh()
    }

    fun selectDirectory(directoryId: Long?, subdirectory: String) {
        uiState = uiState.copy(directoryId = directoryId, subdirectory = subdirectory)
        refresh()
    }

    fun thumbnailUrl(videoId: Long): String =
        container.apiClient.videoThumbnailUrl(videoId)

    companion object {
        const val PAGE_SIZE = 24
    }
}
