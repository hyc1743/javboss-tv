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
import com.javboss.tv.data.api.dto.SeriesDto
import com.javboss.tv.data.api.dto.TagDto
import com.javboss.tv.data.api.dto.VideoDto
import kotlinx.coroutines.launch

data class DetailUiState(
    val video: VideoDto? = null,
    val selectedVideoId: Long = 0,
    val selectedLocationId: Long = 0,
    /** 通过 /jav/items/{id}（旧版回退 /jav?search=<code>）获取的完整元数据 */
    val javMeta: JavDto? = null,
    val series: SeriesDto? = null,
    val screenshots: List<ScreenshotDto> = emptyList(),
    val resolvingSamples: Boolean = false,
    val sampleError: String? = null,
    val savingRating: Boolean = false,
    val ratingError: String? = null,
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

    fun load(videoId: Long, javCode: String?, javId: Long = 0L, locationId: Long = 0L) {
        viewModelScope.launch {
            uiState = uiState.copy(
                loading = true,
                error = null,
                selectedVideoId = videoId,
                selectedLocationId = locationId,
                sampleError = null,
                ratingError = null,
            )
            try {
                val video = container.videoRepository.getVideo(videoId)
                val resolvedLocationId = locationId.takeIf { it > 0 } ?: video.locationId
                uiState = uiState.copy(
                    video = video,
                    selectedVideoId = video.id,
                    selectedLocationId = resolvedLocationId,
                )

                // 完整 JAV 元数据：优先使用上游 v2.x 的 GET /jav/items/{id}，失败时回退 /jav?search=<code>
                val targetJavId = javId.takeIf { it > 0 } ?: video.jav?.id ?: video.javId ?: 0L
                val code = javCode ?: video.jav?.code
                val meta: JavDto? = when {
                    targetJavId > 0 -> container.videoRepository.getJavItem(targetJavId)
                        ?: code?.takeIf { it.isNotBlank() }?.let { lookupJavByCode(it) }
                    !code.isNullOrBlank() -> lookupJavByCode(code)
                    else -> null
                }
                uiState = uiState.copy(javMeta = meta)

                // 系列信息：新版已内嵌在 jav.series，仅当缺失时再请求 /jav/series/{id}
                val series = meta?.series ?: meta?.seriesId?.takeIf { it > 0 }?.let { sid ->
                    container.videoRepository.getJavSeries(sid)
                }
                if (series != null) {
                    uiState = uiState.copy(series = series)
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

    private suspend fun lookupJavByCode(code: String): JavDto? =
        runCatching {
            container.videoRepository.searchJavs(limit = 5, offset = 0, search = code)
                .items.firstOrNull { it.code.equals(code, ignoreCase = true) }
        }.getOrNull()

    fun selectVideoFile(video: VideoDto) {
        uiState = uiState.copy(
            selectedVideoId = video.id,
            selectedLocationId = video.locationId,
        )
        viewModelScope.launch {
            val shots = container.videoRepository.listVideoScreenshots(video.id)
            uiState = uiState.copy(screenshots = shots)
        }
    }

    // ---------------- 喜爱度评分 ----------------

    fun updateFavoriteRating(rating: Double) {
        val javId = uiState.javMeta?.id ?: return
        viewModelScope.launch {
            uiState = uiState.copy(savingRating = true, ratingError = null)
            runCatching { container.videoRepository.updateJavFavoriteRating(javId, rating) }
                .onSuccess { updated ->
                    uiState = uiState.copy(
                        javMeta = updated,
                        series = updated.series ?: uiState.series,
                        savingRating = false,
                    )
                }
                .onFailure { err ->
                    uiState = uiState.copy(
                        savingRating = false,
                        ratingError = err.message ?: "保存评分失败",
                        sessionExpired = err is AuthExpiredException,
                    )
                }
        }
    }

    // ---------------- 官方样品图 ----------------

    fun resolveSampleImages() {
        val jav = uiState.javMeta ?: return
        if (uiState.resolvingSamples) return
        viewModelScope.launch {
            uiState = uiState.copy(resolvingSamples = true, sampleError = null)
            runCatching { container.videoRepository.resolveJavSampleImages(jav.id) }
                .onSuccess { images ->
                    uiState = uiState.copy(
                        javMeta = uiState.javMeta?.copy(sampleImages = images),
                        resolvingSamples = false,
                    )
                }
                .onFailure { err ->
                    uiState = uiState.copy(
                        resolvingSamples = false,
                        sampleError = err.message ?: "加载样品图失败",
                        sessionExpired = err is AuthExpiredException,
                    )
                }
        }
    }

    // ---------------- 回作品库筛选 ----------------

    /** 点标签/演员/片商/系列：写入筛选请求，由外层负责返回作品库 */
    fun requestFilterByTag(tag: TagDto) {
        container.pendingJavFilter.value = JavFilterRequest(tagId = tag.id)
    }

    fun requestFilterByIdol(idol: IdolDto, preferChinese: Boolean) {
        container.pendingJavFilter.value =
            JavFilterRequest(idolId = idol.id, idolName = idol.displayName(preferChinese))
    }

    fun requestFilterByStudio() {
        val studio = uiState.javMeta?.studio ?: return
        container.pendingJavFilter.value =
            JavFilterRequest(studioId = studio.id, studioName = studio.name)
    }

    fun requestFilterBySeries(preferZh: Boolean) {
        val meta = uiState.javMeta ?: return
        val sid = meta.seriesId ?: uiState.series?.id ?: return
        val name = uiState.series?.displayName(preferZh) ?: ""
        container.pendingJavFilter.value =
            JavFilterRequest(seriesId = sid, seriesName = name)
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

    fun sampleImageUrl(javId: Long, index: Int, variant: String = "thumbnail"): String =
        container.apiClient.javSampleImageUrl(javId, index, variant)
}
