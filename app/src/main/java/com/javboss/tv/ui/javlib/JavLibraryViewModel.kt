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
import com.javboss.tv.data.IdolProfileFilter
import com.javboss.tv.data.api.AuthExpiredException
import com.javboss.tv.data.api.dto.FavoriteGroupDto
import com.javboss.tv.data.api.dto.IdolDto
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.data.api.dto.PrefixDto
import com.javboss.tv.data.api.dto.SeriesDto
import com.javboss.tv.data.api.dto.StudioDto
import com.javboss.tv.data.api.dto.TagCategoryDto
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

/** 收藏夹维度（对齐 JavBoss v2.x 四类收藏夹） */
enum class FavoriteEntityType(val apiEntity: String, val label: String, val unitLabel: String) {
    JAV("jav", "作品收藏", "部作品"),
    IDOL("idol", "演员收藏", "位演员"),
    STUDIO("studio", "片商收藏", "家片商"),
    SERIES("series", "系列收藏", "个系列"),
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
    WATCHED("观看时长", "watched_asc", "watched", "短→长", "长→短", false),
    FAVORITE_RATING("喜爱度", "favorite_rating_asc", "favorite_rating", "低→高", "高→低", false),
}

/** 演员全量排序选项（对齐 web/src/constants/jav.js 的 8 项 IDOL_SORT_OPTIONS） */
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
    HIPS("臀围", "hips_asc", "hips", "小→大", "大→小", false),
    WAIST("腰围", "waist", "waist_desc", "小→大", "大→小", true),
    CUP("罩杯", "cup_asc", "cup", "小→大", "大→小", false),
}

data class JavFilterState(
    val search: String = "",
    val prefix: String = "",
    val tagIds: Set<Long> = emptySet(),
    val actorCounts: Set<Int> = emptySet(),
    val movieType: String = "",
    val favoriteRatingMin: Double? = null,
    val sort: JavSort = JavSort.RECENT,
    val sortAsc: Boolean = false,
    val random: Boolean = false,
    val seed: Long? = null,
    // 从演员/片商/系列/收藏夹点进来的实体筛选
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

    val favoriteRatingMax: Double? get() = favoriteRatingMin?.let { 5.0 }

    val hasEntityFilter: Boolean
        get() = idolId != null || studioId != null || seriesId != null || favoriteGroupId != null

    val hasAdvancedFilter: Boolean
        get() = movieType.isNotBlank() || actorCounts.isNotEmpty() || favoriteRatingMin != null

    val hasAnyFilterChips: Boolean
        get() = hasEntityFilter || hasAdvancedFilter || prefix.isNotBlank() || tagIds.isNotEmpty()

    /** 顶栏展示的实体筛选标签，如 "演员：桃乃木香奈" */
    val entityLabel: String
        get() = when {
            idolId != null -> "演员：$idolName"
            studioId != null -> "片商：$studioName"
            seriesId != null -> "系列：$seriesName"
            favoriteGroupId != null -> "收藏夹：$favoriteGroupName"
            else -> ""
        }

    val movieTypeLabel: String
        get() = when (movieType) {
            "censored" -> "有码"
            "uncensored" -> "无码"
            "unknown" -> "类型未知"
            else -> ""
        }
}

/** 演员/片商/系列/收藏夹共用的分页状态 */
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
    val tagCategories: List<TagCategoryDto> = emptyList(),
    val subTab: JavSubTab = JavSubTab.WORKS,
    val idolPage: EntityPage<IdolDto> = EntityPage(),
    val studioPage: EntityPage<StudioDto> = EntityPage(),
    val seriesPage: EntityPage<SeriesDto> = EntityPage(),
    val favoritesPage: EntityPage<FavoriteGroupDto> = EntityPage(),
    val favoriteEntityType: FavoriteEntityType = FavoriteEntityType.JAV,
    val idolSearch: String = "",
    val idolSort: IdolSort = IdolSort.WORK,
    val idolSortAsc: Boolean = false,
    val idolProfileFilter: IdolProfileFilter = IdolProfileFilter(),
    val idolFavoriteGroupId: Long? = null,
    val idolFavoriteGroupName: String = "",
    val studioSearch: String = "",
    val studioFavoriteGroupId: Long? = null,
    val studioFavoriteGroupName: String = "",
    val seriesSearch: String = "",
    val seriesFavoriteGroupId: Long? = null,
    val seriesFavoriteGroupName: String = "",
)

class JavLibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as JavBossApp).container

    var uiState by mutableStateOf(JavLibUiState())
        private set

    /** 点开详情时记录卡片下标，返回后把焦点恢复到这张卡片上 */
    var pendingFocusIndex by mutableIntStateOf(-1)

    private var searchJob: Job? = null
    private var entitySearchJob: Job? = null
    private var filterOptionsJob: Job? = null

    init {
        loadStaticFilterMetadata()
        refresh()
    }

    private fun loadStaticFilterMetadata() {
        viewModelScope.launch {
            runCatching { container.videoRepository.listJavTagCategories() }
                .onSuccess { uiState = uiState.copy(tagCategories = it) }
            refreshDynamicFilterOptions()
        }
    }

    /** 优先调用上游 /jav/filter-options 获取联动计数，旧版服务端自动降级到 /jav/prefixes + /jav/tags */
    private fun refreshDynamicFilterOptions() {
        filterOptionsJob?.cancel()
        filterOptionsJob = viewModelScope.launch {
            val f = uiState.filter
            val dynamic = runCatching {
                container.videoRepository.listJavFilterOptions(
                    search = f.search,
                    idolIds = listOfNotNull(f.idolId),
                    tagIds = f.tagIds.toList(),
                    studioId = f.studioId,
                    seriesId = f.seriesId,
                    prefix = f.prefix,
                    actorCounts = f.actorCounts.toList(),
                    movieType = f.movieType,
                    favoriteRatingMin = f.favoriteRatingMin,
                    favoriteRatingMax = f.favoriteRatingMax,
                    favoriteGroupId = f.favoriteGroupId,
                )
            }.getOrNull()

            if (dynamic != null) {
                uiState = uiState.copy(
                    prefixes = dynamic.prefixes,
                    tags = dynamic.tags,
                )
            } else {
                if (uiState.prefixes.isEmpty()) {
                    runCatching { container.videoRepository.listJavPrefixes() }
                        .onSuccess { uiState = uiState.copy(prefixes = it) }
                }
                if (uiState.tags.isEmpty()) {
                    runCatching { container.videoRepository.listJavTags() }
                        .onSuccess { uiState = uiState.copy(tags = it) }
                }
            }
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
            actorCounts = f.actorCounts.toList(),
            movieType = f.movieType,
            favoriteRatingMin = f.favoriteRatingMin,
            favoriteRatingMax = f.favoriteRatingMax,
            // 修复随机模式：上游仅在 sort="random" 时使用 stable_random_rank(seed)
            sort = if (f.random) "random" else f.sortValue,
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

    /** 筛选变更统一入口：更新 filter 后重新拉第一页并刷新联动筛选计数 */
    private fun updateFilter(
        refreshOptions: Boolean = true,
        transform: (JavFilterState) -> JavFilterState,
    ) {
        uiState = uiState.copy(filter = transform(uiState.filter))
        refresh()
        if (refreshOptions) refreshDynamicFilterOptions()
    }

    fun onSearchChange(value: String) {
        uiState = uiState.copy(filter = uiState.filter.copy(search = value))
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(400)
            refresh()
            refreshDynamicFilterOptions()
        }
    }

    fun selectPrefix(prefix: String) = updateFilter {
        it.copy(prefix = if (it.prefix == prefix) "" else prefix)
    }

    fun toggleTag(tagId: Long) = updateFilter {
        it.copy(tagIds = if (tagId in it.tagIds) it.tagIds - tagId else it.tagIds + tagId)
    }

    fun selectMovieType(movieType: String) = updateFilter {
        it.copy(movieType = movieType)
    }

    fun toggleActorCount(count: Int) = updateFilter {
        val next = if (count in it.actorCounts) it.actorCounts - count else it.actorCounts + count
        it.copy(actorCounts = next)
    }

    fun clearActorCounts() = updateFilter { it.copy(actorCounts = emptySet()) }

    fun selectMinFavoriteRating(minRating: Double?) = updateFilter {
        it.copy(favoriteRatingMin = minRating)
    }

    fun clearAdvancedFilters() = updateFilter {
        it.copy(movieType = "", actorCounts = emptySet(), favoriteRatingMin = null)
    }

    /** 排序浮层直接设置方式 + 方向（关闭随机模式） */
    fun setSort(sort: JavSort, asc: Boolean) = updateFilter(refreshOptions = false) {
        it.copy(sort = sort, sortAsc = asc, random = false, seed = null)
    }

    fun setIdolSort(sort: IdolSort, asc: Boolean) {
        uiState = uiState.copy(idolSort = sort, idolSortAsc = asc)
        refreshIdols()
    }

    fun clearTags() = updateFilter { it.copy(tagIds = emptySet()) }

    /** 随机模式：开启时生成一个种子（翻页期间保持，保证顺序稳定） */
    fun toggleRandom() = updateFilter(refreshOptions = false) {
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

    // ---------------- 收藏夹（四类实体） ----------------

    fun selectFavoriteEntityType(type: FavoriteEntityType) {
        if (uiState.favoriteEntityType == type && uiState.favoritesPage.loaded) return
        uiState = uiState.copy(favoriteEntityType = type)
        refreshFavorites(type)
    }

    fun refreshFavorites(entityType: FavoriteEntityType = uiState.favoriteEntityType) {
        viewModelScope.launch {
            uiState = uiState.copy(favoritesPage = uiState.favoritesPage.copy(loading = true))
            runCatching { container.videoRepository.listFavoriteGroups(entityType.apiEntity) }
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

    /** 点收藏夹 → 按收藏夹类型跳转到作品 / 演员 / 片商 / 系列页签并筛选 */
    fun openFavoriteGroup(group: FavoriteGroupDto) {
        when (uiState.favoriteEntityType) {
            FavoriteEntityType.JAV -> {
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
            FavoriteEntityType.IDOL -> {
                uiState = uiState.copy(
                    subTab = JavSubTab.IDOLS,
                    idolFavoriteGroupId = group.id,
                    idolFavoriteGroupName = group.name,
                )
                refreshIdols()
            }
            FavoriteEntityType.STUDIO -> {
                uiState = uiState.copy(
                    subTab = JavSubTab.STUDIOS,
                    studioFavoriteGroupId = group.id,
                    studioFavoriteGroupName = group.name,
                )
                refreshStudios()
            }
            FavoriteEntityType.SERIES -> {
                uiState = uiState.copy(
                    subTab = JavSubTab.SERIES,
                    seriesFavoriteGroupId = group.id,
                    seriesFavoriteGroupName = group.name,
                )
                refreshSeries()
            }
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
                    limit = ENTITY_PAGE_SIZE,
                    offset = 0,
                    search = s.idolSearch,
                    sort = if (s.idolSortAsc) s.idolSort.ascValue else s.idolSort.descValue,
                    favoriteGroupId = s.idolFavoriteGroupId,
                    profileFilter = s.idolProfileFilter,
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
                    limit = ENTITY_PAGE_SIZE,
                    offset = p.items.size,
                    search = s.idolSearch,
                    sort = if (s.idolSortAsc) s.idolSort.ascValue else s.idolSort.descValue,
                    favoriteGroupId = s.idolFavoriteGroupId,
                    profileFilter = s.idolProfileFilter,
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

    fun updateIdolProfileFilter(filter: IdolProfileFilter) {
        uiState = uiState.copy(idolProfileFilter = filter)
        refreshIdols()
    }

    fun clearIdolProfileFilter() {
        uiState = uiState.copy(idolProfileFilter = IdolProfileFilter())
        refreshIdols()
    }

    fun clearIdolFavoriteGroup() {
        uiState = uiState.copy(idolFavoriteGroupId = null, idolFavoriteGroupName = "")
        refreshIdols()
    }

    /** 点演员 → 回作品页签按 idol_ids 过滤 */
    fun filterByIdol(idol: IdolDto, preferChinese: Boolean) {
        uiState = uiState.copy(subTab = JavSubTab.WORKS)
        updateFilter {
            it.copy(
                idolId = idol.id, idolName = idol.displayName(preferChinese),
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
                container.videoRepository.listJavStudios(
                    limit = ENTITY_PAGE_SIZE,
                    offset = 0,
                    search = uiState.studioSearch,
                    favoriteGroupId = uiState.studioFavoriteGroupId,
                )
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
                container.videoRepository.listJavStudios(
                    limit = ENTITY_PAGE_SIZE,
                    offset = p.items.size,
                    search = uiState.studioSearch,
                    favoriteGroupId = uiState.studioFavoriteGroupId,
                )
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

    fun clearStudioFavoriteGroup() {
        uiState = uiState.copy(studioFavoriteGroupId = null, studioFavoriteGroupName = "")
        refreshStudios()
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
                container.videoRepository.listJavSeries(
                    limit = ENTITY_PAGE_SIZE,
                    offset = 0,
                    search = uiState.seriesSearch,
                    favoriteGroupId = uiState.seriesFavoriteGroupId,
                )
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
                container.videoRepository.listJavSeries(
                    limit = ENTITY_PAGE_SIZE,
                    offset = p.items.size,
                    search = uiState.seriesSearch,
                    favoriteGroupId = uiState.seriesFavoriteGroupId,
                )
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

    fun clearSeriesFavoriteGroup() {
        uiState = uiState.copy(seriesFavoriteGroupId = null, seriesFavoriteGroupName = "")
        refreshSeries()
    }

    fun filterBySeries(series: SeriesDto, preferZh: Boolean) {
        uiState = uiState.copy(subTab = JavSubTab.WORKS)
        updateFilter {
            it.copy(
                seriesId = series.id, seriesName = series.displayName(preferZh),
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
