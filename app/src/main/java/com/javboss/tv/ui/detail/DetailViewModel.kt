package com.javboss.tv.ui.detail

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.javboss.tv.JavBossApp
import com.javboss.tv.JavFilterRequest
import com.javboss.tv.data.api.AuthExpiredException
import com.javboss.tv.data.api.dto.FavoriteGroupDto
import com.javboss.tv.data.api.dto.IdolDto
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.data.api.dto.ScreenshotDto
import com.javboss.tv.data.api.dto.TagDto
import com.javboss.tv.data.api.dto.VideoDto
import kotlinx.coroutines.launch

data class DetailUiState(
    val video: VideoDto? = null,
    /** 通过 /jav?search=<code> 精确匹配拿到的完整元数据（含片商/标签/演员） */
    val javMeta: JavDto? = null,
    val seriesName: String = "",
    val screenshots: List<ScreenshotDto> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val sessionExpired: Boolean = false,
)

data class FavoriteUiState(
    val groups: List<FavoriteGroupDto> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val loading: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val saved: Boolean = false,
)

class DetailViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as JavBossApp).container

    var uiState by mutableStateOf(DetailUiState())
        private set

    var favoriteState by mutableStateOf(FavoriteUiState())
        private set

    /**
     * @param javCode 从列表页带过来的番号；/videos/{id} 详情不内嵌 JAV 元数据，
     *   需要用它搜索 /jav 精确匹配出完整条目（对齐网页版 JavDetailModal 的数据源）
     */
    fun load(videoId: Long, javCode: String?) {
        viewModelScope.launch {
            uiState = uiState.copy(loading = true, error = null)
            try {
                val video = container.videoRepository.getVideo(videoId)
                uiState = uiState.copy(video = video)

                // 完整 JAV 元数据
                val code = javCode ?: video.jav?.code
                if (!code.isNullOrBlank()) {
                    val meta = runCatching {
                        container.videoRepository.searchJavs(limit = 5, offset = 0, search = code)
                            .items.firstOrNull { it.code.equals(code, ignoreCase = true) }
                    }.getOrNull()
                    uiState = uiState.copy(javMeta = meta)

                    // 系列名（/jav 列表项只有 series_id，需要单独取）
                    val sid = meta?.seriesId
                    if (sid != null && sid > 0) {
                        val series = container.videoRepository.getJavSeries(sid)
                        if (series != null) uiState = uiState.copy(seriesName = series.name)
                    }
                }

                // 视频截图
                val shots = container.videoRepository.listVideoScreenshots(videoId)
                uiState = uiState.copy(screenshots = shots, loading = false)
            } catch (e: AuthExpiredException) {
                uiState = uiState.copy(loading = false, sessionExpired = true)
            } catch (e: Exception) {
                uiState = uiState.copy(loading = false, error = e.message ?: "加载失败")
            }
        }
    }

    // ---------------- 回作品库筛选 ----------------

    /** 点标签/演员/片商/系列：写入筛选请求，由外层负责返回作品库 */
    fun requestFilterByTag(tag: TagDto) {
        container.pendingJavFilter.value = JavFilterRequest(tagId = tag.id)
    }

    fun requestFilterByIdol(idol: IdolDto) {
        container.pendingJavFilter.value =
            JavFilterRequest(idolId = idol.id, idolName = idol.displayName)
    }

    fun requestFilterByStudio() {
        val studio = uiState.javMeta?.studio ?: return
        container.pendingJavFilter.value =
            JavFilterRequest(studioId = studio.id, studioName = studio.name)
    }

    fun requestFilterBySeries() {
        val meta = uiState.javMeta ?: return
        val sid = meta.seriesId ?: return
        container.pendingJavFilter.value =
            JavFilterRequest(seriesId = sid, seriesName = uiState.seriesName)
    }

    // ---------------- 收藏 ----------------

    /** 打开收藏弹窗时加载：全部收藏夹 + 当前作品的选中状态 */
    fun loadFavorites() {
        val javId = uiState.javMeta?.id ?: return
        viewModelScope.launch {
            favoriteState = favoriteState.copy(loading = true, error = null, saved = false)
            try {
                val groups = container.videoRepository.listJavFavoriteGroups()
                val selected = container.videoRepository.getJavFavoriteSelection(javId)
                favoriteState = FavoriteUiState(
                    groups = groups,
                    selected = selected.toSet(),
                    loading = false,
                )
            } catch (e: Exception) {
                favoriteState = favoriteState.copy(
                    loading = false,
                    error = e.message ?: "加载收藏夹失败",
                )
            }
        }
    }

    fun toggleFavoriteGroup(groupId: Long) {
        val sel = favoriteState.selected
        favoriteState = favoriteState.copy(
            selected = if (groupId in sel) sel - groupId else sel + groupId,
            saved = false,
        )
    }

    fun createFavoriteGroup(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            try {
                val group = container.videoRepository.createJavFavoriteGroup(trimmed)
                favoriteState = favoriteState.copy(
                    groups = favoriteState.groups + group,
                    selected = favoriteState.selected + group.id,
                    error = null,
                    saved = false,
                )
            } catch (e: Exception) {
                favoriteState = favoriteState.copy(error = "创建失败：名称可能重复")
            }
        }
    }

    /** 保存选中状态到服务端 */
    fun saveFavorites() {
        val javId = uiState.javMeta?.id ?: return
        viewModelScope.launch {
            favoriteState = favoriteState.copy(saving = true)
            try {
                container.videoRepository.replaceJavFavoriteGroups(
                    javId,
                    favoriteState.selected.toList(),
                )
                favoriteState = favoriteState.copy(saving = false, saved = true)
            } catch (e: Exception) {
                favoriteState = favoriteState.copy(
                    saving = false,
                    error = e.message ?: "保存失败",
                )
            }
        }
    }

    /** 详情页大图：有 JAV 封面用封面，否则用视频缩略图 */
    fun coverUrl(video: VideoDto): String {
        val code = uiState.javMeta?.code ?: video.jav?.code
        return if (!code.isNullOrBlank()) container.apiClient.javCoverUrl(code)
        else container.apiClient.videoThumbnailUrl(video.id)
    }

    fun screenshotUrl(videoId: Long, name: String): String =
        container.apiClient.videoScreenshotUrl(videoId, name)

    fun idolCoverUrl(code: String): String = container.apiClient.javCoverUrl(code)
}
