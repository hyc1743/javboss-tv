package com.javboss.tv.ui.javlib

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.javboss.tv.data.api.dto.PrefixDto
import com.javboss.tv.data.api.dto.SeriesDto
import com.javboss.tv.data.api.dto.StudioDto
import com.javboss.tv.data.api.dto.TagDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** 作品库内的子页签，对齐网页版 JavRoute 的 list/idol/studio/series + 收藏夹 */
enum class JavSubTab(val label: String) {
    WORKS("作品"),
    IDOLS("演员"),
    STUDIOS("片商"),
    SERIES("系列"),
    FAVORITES("收藏"),
}

/** 与网页版一致的 JAV 排序选项（见 web/src/constants/jav.js） */
enum class JavSort(
    val label: String,
    val ascValue: String,
    val descValue: String,
    val ascLabel: String,
    val descLabel: String,
    val defaultAsc: Boolean,
) {
    RECENT("加入时间", "recent_asc", "recent", "远→近", "近→远", false),
    CODE("番号", "code", "code_desc", "A→Z", "Z→A", true),
    DURATION("时长", "duration_asc", "duration", "短→长", "长→短", false),
    RELEASE("发行时间", "release_asc", "release", "远→近", "近→远", false),
    PLAY_COUNT("播放次数", "play_count_asc", "play_count", "少→多", "多→少", false),
}

/** 演员排序选项（见 web/src/constants/jav.js 的 IDOL_SORT_OPTIONS，取常用 6 项） */
enum class IdolSort(
    val label: String,
    val ascValue: String,
    val descValue: String,
    val ascLabel: String,
    val descLabel: String,
    val defaultAsc: Boolean,
) {
    WORK("作品数", "work_asc", "work", "少→多", "多→少", false),
    RECENT("加入时间", "recent_asc", "recent", "远→近", "近→远", false),
    AGE("年龄", "birth", "birth_asc", "小→大", "大→小", true),
    HEIGHT("身高", "height", "height_desc", "低→高", "高→低", true),
    BUST("胸围", "bust_asc", "bust", "小→大", "大→小", false),
    CUP("罩杯", "cup_asc", "cup", "小→大", "大→小", false),
}

data class JavFilterState(
    val search: String = "",
    val prefix: String = "",
    val tagIds: Set<Long> = emptySet(),
    val solo: Boolean = false,
    val sort: JavSort = JavSort.RECENT,
    val sortAsc: Boolean = false,
    val random: Boolean = false,
    val seed: Long? = null,
    // 从演员/片商/系列页签点进来的实体筛选
    val idolId: Long? = null,
    val idolName: String = "",
    val studioId: Long? = null,
    val studioName: String = "",
    val seriesId: Long? = null,
    val seriesName: String = "",
    val favoriteGroupId: Long? = null,
    val favoriteGroupName: String = "",
) {
    val sortValue: String get() = if (sortAsc) sort.ascValue else sort.descValue

    val hasEntityFilter: Boolean
        get() = idolId != null || studioId != null || seriesId != null || favoriteGroupId != null

    /** 顶栏展示的实体筛选标签，如 "演员：桃乃木香奈" */
    val entityLabel: String
        get() = when {
            idolId != null -> "演员：$idolName"
            studioId != null -> "片商：$studioName"
            seriesId != null -> "系列：$seriesName"
            favoriteGroupId != null -> "收藏夹：$favoriteGroupName"
            else -> ""
        }
}

/** 演员/片商/系列三个列表共用的分页状态 */
data class EntityPage<T>(
    val items: List<T> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val loaded: Boolean = false,
)

data class JavLibUiState(
    val items: List<JavDto> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: String? = null,
    val sessionExpired: Boolean = false,
    val filter: JavFilterState = JavFilterState(),
    val prefixes: List<PrefixDto> = emptyList(),
    val tags: List<TagDto> = emptyList(),
    val subTab: JavSubTab = JavSubTab.WORKS,
    val idolPage: EntityPage<IdolDto> = EntityPage(),
    val studioPage: EntityPage<StudioDto> = EntityPage(),
    val seriesPage: EntityPage<SeriesDto> = EntityPage(),
    val favoritesPage: EntityPage<FavoriteGroupDto> = EntityPage(),
    val idolSearch: String = "",
    val idolSort: IdolSort = IdolSort.WORK,
    val idolSortAsc: Boolean = false,
    val studioSearch: String = "",
    val seriesSearch: String = "",
)

class JavLibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as JavBossApp).container

    var uiState by mutableStateOf(JavLibUiState())
        private set

    /** 点开详情时记录卡片下标，返回后把焦点恢复到这张卡片上 */
    var pendingFocusIndex by mutableIntStateOf(-1)

    private var searchJob: Job? = null
    private var entitySearchJob: Job? = null

    init {
        loadFilterOptions()
        refresh()
    }

    private fun loadFilterOptions() {
        viewModelScope.launch {
            runCatching { container.videoRepository.listJavPrefixes() }
                .onSuccess { uiState = uiState.copy(prefixes = it) }
            runCatching { container.videoRepository.listJavTags() }
                .onSuccess { uiState = uiState.copy(tags = it) }
        }
    }

    // ---------------- 作品（/jav） ----------------

    private suspend fun fetchWorks(limit: Int, offset: Int) = uiState.filter.let { f ->
        container.videoRepository.searchJavs(
            limit = limit,
            offset = offset,
            search = f.search,
            idolIds = listOfNotNull(f.idolId),
            tagIds = f.tagIds.toList(),
            studioId = f.studioId,
            seriesId = f.seriesId,
            prefix = f.prefix,
            solo = f.solo,
            sort = if (f.random) "" else f.sortValue,
            seed = if (f.random) f.seed else null,
            favoriteGroupId = f.favoriteGroupId,
        )
    }

    fun refresh() {
        viewModelScope.launch {
            uiState = uiState.copy(loading = true, error = null)
            try {
                val res = fetchWorks(PAGE_SIZE, 0)
                uiState = uiState.copy(
                    items = res.items,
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
                val res = fetchWorks(PAGE_SIZE, s.items.size)
                // 服务端排序键不稳定时跨页可能返回重复 id，合并时按 id 去重
                val merged = (s.items + res.items).distinctBy { it.id }
                uiState = uiState.copy(
                    items = merged,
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

    /** 筛选变更统一入口：更新 filter 后重新拉第一页 */
    private fun updateFilter(transform: (JavFilterState) -> JavFilterState) {
        uiState = uiState.copy(filter = transform(uiState.filter))
        refresh()
    }

    fun onSearchChange(value: String) {
        uiState = uiState.copy(filter = uiState.filter.copy(search = value))
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(400)
            refresh()
        }
    }

    fun selectPrefix(prefix: String) = updateFilter {
        it.copy(prefix = if (it.prefix == prefix) "" else prefix)
    }

    fun toggleTag(tagId: Long) = updateFilter {
        it.copy(tagIds = if (tagId in it.tagIds) it.tagIds - tagId else it.tagIds + tagId)
    }

    fun toggleSolo() = updateFilter { it.copy(solo = !it.solo) }

    /** 排序浮层直接设置方式 + 方向（关闭随机模式） */
    fun setSort(sort: JavSort, asc: Boolean) = updateFilter {
        it.copy(sort = sort, sortAsc = asc, random = false, seed = null)
    }

    fun setIdolSort(sort: IdolSort, asc: Boolean) {
        uiState = uiState.copy(idolSort = sort, idolSortAsc = asc)
        refreshIdols()
    }

    fun clearTags() = updateFilter { it.copy(tagIds = emptySet()) }

    /** 选排序基准；重复点同一个则翻转升降序 */
    fun selectSort(sort: JavSort) = updateFilter {
        if (it.sort == sort) it.copy(sortAsc = !it.sortAsc)
        else it.copy(sort = sort, sortAsc = false)
    }

    /** 随机模式：开启时生成一个种子（翻页期间保持，保证顺序稳定） */
    fun toggleRandom() = updateFilter {
        if (it.random) it.copy(random = false, seed = null)
        else it.copy(random = true, seed = Random.nextLong(1, Long.MAX_VALUE))
    }

    fun clearEntityFilter() = updateFilter {
        it.copy(
            idolId = null, idolName = "",
            studioId = null, studioName = "",
            seriesId = null, seriesName = "",
            favoriteGroupId = null, favoriteGroupName = "",
        )
    }

    // ---------------- 子页签切换 ----------------

    fun selectSubTab(tab: JavSubTab) {
        uiState = uiState.copy(subTab = tab)
        when (tab) {
            JavSubTab.IDOLS -> if (!uiState.idolPage.loaded) refreshIdols()
            JavSubTab.STUDIOS -> if (!uiState.studioPage.loaded) refreshStudios()
            JavSubTab.SERIES -> if (!uiState.seriesPage.loaded) refreshSeries()
            // 收藏夹每次进都刷新，保证 count 与详情页的增删同步
            JavSubTab.FAVORITES -> refreshFavorites()
            JavSubTab.WORKS -> Unit
        }
    }

    // ---------------- 收藏夹 ----------------

    fun refreshFavorites() {
        viewModelScope.launch {
            uiState = uiState.copy(favoritesPage = uiState.favoritesPage.copy(loading = true))
            runCatching { container.videoRepository.listJavFavoriteGroups() }
                .onSuccess { groups ->
                    uiState = uiState.copy(
                        favoritesPage = EntityPage(
                            items = groups,
                            total = groups.size,
                            endReached = true,
                            loaded = true,
                        ),
                    )
                }
                .onFailure {
                    uiState = uiState.copy(
                        favoritesPage = uiState.favoritesPage.copy(loading = false, loaded = true),
                        sessionExpired = it is AuthExpiredException,
                    )
                }
        }
    }

    /** 点收藏夹 → 回作品页签按 favorite_group_id 过滤 */
    fun filterByFavoriteGroup(group: FavoriteGroupDto) {
        uiState = uiState.copy(subTab = JavSubTab.WORKS)
        updateFilter {
            it.copy(
                favoriteGroupId = group.id, favoriteGroupName = group.name,
                idolId = null, idolName = "",
                studioId = null, studioName = "",
                seriesId = null, seriesName = "",
            )
        }
    }

    /** 应用详情页发来的筛选请求（点标签/演员/片商/系列回筛） */
    fun applyFilterRequest(req: JavFilterRequest) {
        uiState = uiState.copy(subTab = JavSubTab.WORKS)
        updateFilter {
            it.copy(
                idolId = req.idolId, idolName = req.idolName,
                studioId = req.studioId, studioName = req.studioName,
                seriesId = req.seriesId, seriesName = req.seriesName,
                favoriteGroupId = null, favoriteGroupName = "",
                tagIds = req.tagId?.let { id -> setOf(id) } ?: it.tagIds,
            )
        }
    }

    // ---------------- 演员 ----------------

    fun refreshIdols() {
        viewModelScope.launch {
            uiState = uiState.copy(idolPage = uiState.idolPage.copy(loading = true))
            runCatching {
                val s = uiState
                container.videoRepository.listJavIdols(
                    ENTITY_PAGE_SIZE, 0, s.idolSearch,
                    if (s.idolSortAsc) s.idolSort.ascValue else s.idolSort.descValue,
                )
            }.onSuccess { res ->
                uiState = uiState.copy(
                    idolPage = EntityPage(
                        items = res.items,
                        total = res.total,
                        endReached = res.items.size >= res.total,
                        loaded = true,
                    ),
                )
            }.onFailure {
                uiState = uiState.copy(
                    idolPage = uiState.idolPage.copy(loading = false, loaded = true),
                    sessionExpired = it is AuthExpiredException,
                )
            }
        }
    }

    fun loadMoreIdols() {
        val p = uiState.idolPage
        if (p.loading || p.loadingMore || p.endReached) return
        viewModelScope.launch {
            uiState = uiState.copy(idolPage = p.copy(loadingMore = true))
            runCatching {
                val s = uiState
                container.videoRepository.listJavIdols(
                    ENTITY_PAGE_SIZE, p.items.size, s.idolSearch,
                    if (s.idolSortAsc) s.idolSort.ascValue else s.idolSort.descValue,
                )
            }.onSuccess { res ->
                val merged = (p.items + res.items).distinctBy { it.id }
                uiState = uiState.copy(
                    idolPage = uiState.idolPage.copy(
                        items = merged,
                        total = res.total,
                        loadingMore = false,
                        endReached = merged.size >= res.total || res.items.isEmpty(),
                    ),
                )
            }.onFailure {
                uiState = uiState.copy(
                    idolPage = uiState.idolPage.copy(loadingMore = false),
                    sessionExpired = it is AuthExpiredException,
                )
            }
        }
    }

    fun onIdolSearchChange(value: String) {
        uiState = uiState.copy(idolSearch = value)
        debounceEntitySearch { refreshIdols() }
    }

    fun selectIdolSort(sort: IdolSort) {
        uiState = if (uiState.idolSort == sort)
            uiState.copy(idolSortAsc = !uiState.idolSortAsc)
        else
            uiState.copy(idolSort = sort, idolSortAsc = false)
        refreshIdols()
    }

    /** 点演员 → 回作品页签按 idol_ids 过滤（对齐网页 buildIdolUrl 的行为） */
    fun filterByIdol(idol: IdolDto) {
        uiState = uiState.copy(subTab = JavSubTab.WORKS)
        updateFilter {
            it.copy(
                idolId = idol.id, idolName = idol.displayName,
                studioId = null, studioName = "",
                seriesId = null, seriesName = "",
                favoriteGroupId = null, favoriteGroupName = "",
            )
        }
    }

    // ---------------- 片商 ----------------

    fun refreshStudios() {
        viewModelScope.launch {
            uiState = uiState.copy(studioPage = uiState.studioPage.copy(loading = true))
            runCatching {
                container.videoRepository.listJavStudios(ENTITY_PAGE_SIZE, 0, uiState.studioSearch)
            }.onSuccess { res ->
                uiState = uiState.copy(
                    studioPage = EntityPage(
                        items = res.items,
                        total = res.total,
                        endReached = res.items.size >= res.total,
                        loaded = true,
                    ),
                )
            }.onFailure {
                uiState = uiState.copy(
                    studioPage = uiState.studioPage.copy(loading = false, loaded = true),
                    sessionExpired = it is AuthExpiredException,
                )
            }
        }
    }

    fun loadMoreStudios() {
        val p = uiState.studioPage
        if (p.loading || p.loadingMore || p.endReached) return
        viewModelScope.launch {
            uiState = uiState.copy(studioPage = p.copy(loadingMore = true))
            runCatching {
                container.videoRepository.listJavStudios(ENTITY_PAGE_SIZE, p.items.size, uiState.studioSearch)
            }.onSuccess { res ->
                val merged = (p.items + res.items).distinctBy { it.id }
                uiState = uiState.copy(
                    studioPage = uiState.studioPage.copy(
                        items = merged,
                        total = res.total,
                        loadingMore = false,
                        endReached = merged.size >= res.total || res.items.isEmpty(),
                    ),
                )
            }.onFailure {
                uiState = uiState.copy(
                    studioPage = uiState.studioPage.copy(loadingMore = false),
                    sessionExpired = it is AuthExpiredException,
                )
            }
        }
    }

    fun onStudioSearchChange(value: String) {
        uiState = uiState.copy(studioSearch = value)
        debounceEntitySearch { refreshStudios() }
    }

    fun filterByStudio(studio: StudioDto) {
        uiState = uiState.copy(subTab = JavSubTab.WORKS)
        updateFilter {
            it.copy(
                studioId = studio.id, studioName = studio.name,
                idolId = null, idolName = "",
                seriesId = null, seriesName = "",
                favoriteGroupId = null, favoriteGroupName = "",
            )
        }
    }

    // ---------------- 系列 ----------------

    fun refreshSeries() {
        viewModelScope.launch {
            uiState = uiState.copy(seriesPage = uiState.seriesPage.copy(loading = true))
            runCatching {
                container.videoRepository.listJavSeries(ENTITY_PAGE_SIZE, 0, uiState.seriesSearch)
            }.onSuccess { res ->
                uiState = uiState.copy(
                    seriesPage = EntityPage(
                        items = res.items,
                        total = res.total,
                        endReached = res.items.size >= res.total,
                        loaded = true,
                    ),
                )
            }.onFailure {
                uiState = uiState.copy(
                    seriesPage = uiState.seriesPage.copy(loading = false, loaded = true),
                    sessionExpired = it is AuthExpiredException,
                )
            }
        }
    }

    fun loadMoreSeries() {
        val p = uiState.seriesPage
        if (p.loading || p.loadingMore || p.endReached) return
        viewModelScope.launch {
            uiState = uiState.copy(seriesPage = p.copy(loadingMore = true))
            runCatching {
                container.videoRepository.listJavSeries(ENTITY_PAGE_SIZE, p.items.size, uiState.seriesSearch)
            }.onSuccess { res ->
                val merged = (p.items + res.items).distinctBy { it.id }
                uiState = uiState.copy(
                    seriesPage = uiState.seriesPage.copy(
                        items = merged,
                        total = res.total,
                        loadingMore = false,
                        endReached = merged.size >= res.total || res.items.isEmpty(),
                    ),
                )
            }.onFailure {
                uiState = uiState.copy(
                    seriesPage = uiState.seriesPage.copy(loadingMore = false),
                    sessionExpired = it is AuthExpiredException,
                )
            }
        }
    }

    fun onSeriesSearchChange(value: String) {
        uiState = uiState.copy(seriesSearch = value)
        debounceEntitySearch { refreshSeries() }
    }

    fun filterBySeries(series: SeriesDto) {
        uiState = uiState.copy(subTab = JavSubTab.WORKS)
        updateFilter {
            it.copy(
                seriesId = series.id, seriesName = series.name,
                idolId = null, idolName = "",
                studioId = null, studioName = "",
                favoriteGroupId = null, favoriteGroupName = "",
            )
        }
    }

    // ---------------- 工具 ----------------

    private fun debounceEntitySearch(block: () -> Unit) {
        entitySearchJob?.cancel()
        entitySearchJob = viewModelScope.launch {
            delay(400)
            block()
        }
    }

    fun coverUrl(code: String): String = container.apiClient.javCoverUrl(code)

    fun idolCoverUrl(idol: IdolDto): String? =
        idol.coverCode.takeIf { it.isNotBlank() }?.let { coverUrl(it) }

    companion object {
        const val PAGE_SIZE = 24
        const val ENTITY_PAGE_SIZE = 30
    }
}
