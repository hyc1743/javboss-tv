package com.javboss.tv.ui.detail

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.javboss.tv.JavBossApp
import com.javboss.tv.data.api.AuthExpiredException
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.data.api.dto.ScreenshotDto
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

class DetailViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as JavBossApp).container

    var uiState by mutableStateOf(DetailUiState())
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
