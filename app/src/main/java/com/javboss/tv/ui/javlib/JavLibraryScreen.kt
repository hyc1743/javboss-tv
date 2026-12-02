package com.javboss.tv.ui.javlib

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.javboss.tv.JavBossApp
import com.javboss.tv.data.api.dto.IdolDto
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.ui.components.FilterChip
import com.javboss.tv.ui.components.FormatUtils
import com.javboss.tv.ui.components.IdolFilterOverlay
import com.javboss.tv.ui.components.JavBossTopBar
import com.javboss.tv.ui.components.JavFilterOverlay
import com.javboss.tv.ui.components.PrefixPickerOverlay
import com.javboss.tv.ui.components.SearchOverlay
import com.javboss.tv.ui.components.SortChoice
import com.javboss.tv.ui.components.SortPickerOverlay
import com.javboss.tv.ui.components.TagPickerOverlay

/**
 * 作品库（JAV 库）：子页签对齐网页版 JavRoute — 作品/演员/片商/系列/收藏。
 * 适配 JavBoss v2.1.6+：支持影片类型/演员人数/喜爱度/演员身材筛选、联动筛选计数、
 * 标签分类、中文译名、四类收藏夹与封面竖图裁剪位置。
 */
@Composable
fun JavLibraryScreen(
    mainTab: Int,
    onMainTabChange: (Int) -> Unit,
    onOpenVideo: (videoId: Long, code: String?, javId: Long, locationId: Long) -> Unit,
    onSessionExpired: () -> Unit,
    onLogout: () -> Unit,
    viewModel: JavLibraryViewModel = viewModel(),
) {
    val state = viewModel.uiState

    if (state.sessionExpired) {
        LaunchedEffect(Unit) { onSessionExpired() }
        return
    }

    val app = LocalContext.current.applicationContext as JavBossApp
    val serverConfig = app.container.serverConfig.value
    val pendingFilter = app.container.pendingJavFilter.value
    LaunchedEffect(pendingFilter) {
        if (pendingFilter != null) {
            viewModel.applyFilterRequest(pendingFilter)
            app.container.pendingJavFilter.value = null
        }
    }

    // 多文件作品：点击后让用户选哪一个文件
    var pickerTarget by remember { mutableStateOf<JavDto?>(null) }
    // 浮层开关
    var searchOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }
    var idolFilterOpen by remember { mutableStateOf(false) }
    var tagOpen by remember { mutableStateOf(false) }
    var prefixOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }

    val subTabLabels = JavSubTab.entries.map { it.label }
    val isWorks = state.subTab == JavSubTab.WORKS
    val isIdols = state.subTab == JavSubTab.IDOLS

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 22.dp)) {
            JavBossTopBar(
                mainTab = mainTab,
                onMainTabChange = onMainTabChange,
                onSearchClick = { searchOpen = true },
                subTabs = subTabLabels,
                selectedSubTab = JavSubTab.entries.indexOf(state.subTab),
                onSubTabChange = { viewModel.selectSubTab(JavSubTab.entries[it]) },
                randomActive = state.filter.random,
                onRandomClick = if (isWorks) viewModel::toggleRandom else null,
                filterActive = when {
                    isWorks -> state.filter.hasAdvancedFilter
                    isIdols -> state.idolProfileFilter.activeCount > 0
                    else -> false
                },
                filterLabel = when {
                    isIdols && state.idolProfileFilter.activeCount > 0 -> "筛选(${state.idolProfileFilter.activeCount})"
                    else -> "筛选"
                },
                onFilterClick = when {
                    isWorks -> ({ filterOpen = true })
                    isIdols -> ({ idolFilterOpen = true })
                    else -> null
                },
                tagActive = state.filter.tagIds.isNotEmpty(),
                onTagClick = if (isWorks) ({ tagOpen = true }) else null,
                prefixActive = state.filter.prefix.isNotBlank(),
                onPrefixClick = if (isWorks) ({ prefixOpen = true }) else null,
                onSortClick = if (isWorks || isIdols) ({ sortOpen = true }) else null,
                onLogout = onLogout,
            )

            // 当前生效的筛选条件指示条（点击单个即可清除）
            if (isWorks && state.filter.hasAnyFilterChips) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.filter.hasEntityFilter) {
                        FilterChip("${state.filter.entityLabel} ✕", true, viewModel::clearEntityFilter)
                    }
                    if (state.filter.prefix.isNotBlank()) {
                        FilterChip("番号：${state.filter.prefix} ✕", true, { viewModel.selectPrefix(state.filter.prefix) })
                    }
                    if (state.filter.movieType.isNotBlank()) {
                        FilterChip("类型：${state.filter.movieTypeLabel} ✕", true, { viewModel.selectMovieType("") })
                    }
                    if (state.filter.actorCounts.isNotEmpty()) {
                        val label = state.filter.actorCounts.sorted().joinToString("/") {
                            if (it == 0) "无演员" else "${it}人"
                        }
                        FilterChip("人数：$label ✕", true, viewModel::clearActorCounts)
                    }
                    state.filter.favoriteRatingMin?.let { minRating ->
                        FilterChip(
                            "评分：≥${FormatUtils.formatRating(minRating)}★ ✕",
                            true,
                            { viewModel.selectMinFavoriteRating(null) },
                        )
                    }
                    if (state.filter.tagIds.isNotEmpty()) {
                        FilterChip("已选标签 ${state.filter.tagIds.size} 个 ✕", true, viewModel::clearTags)
                    }
                }
            }

            if (isIdols && (state.idolFavoriteGroupId != null || state.idolProfileFilter.activeCount > 0)) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.idolFavoriteGroupId != null) {
                        FilterChip("收藏夹：${state.idolFavoriteGroupName} ✕", true, viewModel::clearIdolFavoriteGroup)
                    }
                    if (state.idolProfileFilter.activeCount > 0) {
                        FilterChip(
                            "身材条件 (${state.idolProfileFilter.activeCount}) ✕",
                            true,
                            viewModel::clearIdolProfileFilter,
                        )
                    }
                }
            }

            if (state.subTab == JavSubTab.STUDIOS && state.studioFavoriteGroupId != null) {
                Spacer(Modifier.height(10.dp))
                Row {
                    FilterChip("收藏夹：${state.studioFavoriteGroupName} ✕", true, viewModel::clearStudioFavoriteGroup)
                }
            }

            if (state.subTab == JavSubTab.SERIES && state.seriesFavoriteGroupId != null) {
                Spacer(Modifier.height(10.dp))
                Row {
                    FilterChip("收藏夹：${state.seriesFavoriteGroupName} ✕", true, viewModel::clearSeriesFavoriteGroup)
                }
            }

            when (state.subTab) {
                JavSubTab.WORKS -> WorksContent(
                    state = state,
                    viewModel = viewModel,
                    preferZhTitle = serverConfig.titleTranslationEnabled,
                    onJavClick = { jav ->
                        when {
                            jav.videos.isEmpty() -> Unit
                            jav.videos.size == 1 -> {
                                val v = jav.videos.first()
                                onOpenVideo(v.id, jav.code, jav.id, v.locationId)
                            }
                            else -> pickerTarget = jav
                        }
                    },
                )
                JavSubTab.IDOLS -> IdolsContent(
                    state = state,
                    viewModel = viewModel,
                    preferChinese = serverConfig.idolPreferChineseName,
                )
                JavSubTab.STUDIOS -> StudiosContent(state, viewModel)
                JavSubTab.SERIES -> SeriesContent(
                    state = state,
                    viewModel = viewModel,
                    preferZhName = serverConfig.seriesTranslationEnabled,
                )
                JavSubTab.FAVORITES -> FavoritesContent(state, viewModel)
            }
        }

        // ---- 浮层 ----
        val (searchValue, searchPlaceholder, onSearchChange) = when (state.subTab) {
            JavSubTab.WORKS -> Triple(state.filter.search, "搜索番号 / 标题 / 译名", viewModel::onSearchChange)
            JavSubTab.IDOLS -> Triple(state.idolSearch, "搜索演员", viewModel::onIdolSearchChange)
            JavSubTab.STUDIOS -> Triple(state.studioSearch, "搜索片商", viewModel::onStudioSearchChange)
            JavSubTab.SERIES -> Triple(state.seriesSearch, "搜索系列", viewModel::onSeriesSearchChange)
            JavSubTab.FAVORITES -> Triple(state.filter.search, "搜索番号 / 标题 / 译名", viewModel::onSearchChange)
        }
        SearchOverlay(
            visible = searchOpen,
            value = searchValue,
            placeholder = searchPlaceholder,
            onValueChange = onSearchChange,
            onDismiss = { searchOpen = false },
        )

        JavFilterOverlay(
            visible = filterOpen && isWorks,
            movieType = state.filter.movieType,
            actorCounts = state.filter.actorCounts,
            favoriteRatingMin = state.filter.favoriteRatingMin,
            onSelectMovieType = viewModel::selectMovieType,
            onToggleActorCount = viewModel::toggleActorCount,
            onSelectMinRating = viewModel::selectMinFavoriteRating,
            onClearAll = viewModel::clearAdvancedFilters,
            onDismiss = { filterOpen = false },
        )

        IdolFilterOverlay(
            visible = idolFilterOpen && isIdols,
            filter = state.idolProfileFilter,
            onChange = viewModel::updateIdolProfileFilter,
            onClearAll = viewModel::clearIdolProfileFilter,
            onDismiss = { idolFilterOpen = false },
        )

        TagPickerOverlay(
            visible = tagOpen,
            tags = state.tags,
            categories = state.tagCategories,
            preferSimplified = serverConfig.tagShowSimplified,
            selectedIds = state.filter.tagIds,
            onToggle = viewModel::toggleTag,
            onClearAll = viewModel::clearTags,
            onDismiss = { tagOpen = false },
        )

        PrefixPickerOverlay(
            visible = prefixOpen,
            prefixes = state.prefixes,
            selectedPrefix = state.filter.prefix,
            onSelect = viewModel::selectPrefix,
            onDismiss = { prefixOpen = false },
        )

        // 排序选项：当前方式显示反向（点击即切换），其余方式显示默认方向
        val sortChoices = if (isWorks) {
            JavSort.entries.map { s ->
                val isCurrent = state.filter.sort == s && !state.filter.random
                val asc = if (isCurrent) !state.filter.sortAsc else s.defaultAsc
                SortChoice(
                    label = "${s.label}：${if (asc) s.ascLabel else s.descLabel}",
                    value = if (asc) s.ascValue else s.descValue,
                    isCurrent = isCurrent,
                )
            }
        } else {
            IdolSort.entries.map { s ->
                val isCurrent = state.idolSort == s
                val asc = if (isCurrent) !state.idolSortAsc else s.defaultAsc
                SortChoice(
                    label = "${s.label}：${if (asc) s.ascLabel else s.descLabel}",
                    value = if (asc) s.ascValue else s.descValue,
                    isCurrent = isCurrent,
                )
            }
        }
        SortPickerOverlay(
            visible = sortOpen,
            title = if (isWorks) "作品排序" else "演员排序",
            choices = sortChoices,
            onPick = { value ->
                if (isWorks) {
                    val s = JavSort.entries.first { value == it.ascValue || value == it.descValue }
                    viewModel.setSort(s, value == s.ascValue)
                } else {
                    val s = IdolSort.entries.first { value == it.ascValue || value == it.descValue }
                    viewModel.setIdolSort(s, value == s.ascValue)
                }
            },
            onDismiss = { sortOpen = false },
        )
    }

    // 多文件选择弹窗
    pickerTarget?.let { jav ->
        AlertDialog(
            onDismissRequest = { pickerTarget = null },
            title = { androidx.compose.material3.Text(jav.code) },
            text = {
                Column {
                    jav.videos.forEach { video ->
                        TextButton(onClick = {
                            pickerTarget = null
                            onOpenVideo(video.id, jav.code, jav.id, video.locationId)
                        }) {
                            androidx.compose.material3.Text(video.filename)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickerTarget = null }) {
                    androidx.compose.material3.Text("取消")
                }
            },
        )
    }
}

// ---------------- 作品页签 ----------------

@Composable
private fun WorksContent(
    state: JavLibUiState,
    viewModel: JavLibraryViewModel,
    preferZhTitle: Boolean,
    onJavClick: (JavDto) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val s = viewModel.uiState
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            s.items.isNotEmpty() && lastVisible >= s.items.size - 6
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) viewModel.loadMore()
    }

    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("加载中…", style = MaterialTheme.typography.bodyLarge)
        }
        state.error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("出错了：${state.error}", color = MaterialTheme.colorScheme.error)
        }
        state.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("没有符合条件的作品")
        }
        else -> {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(state.items.size) {
                val idx = viewModel.pendingFocusIndex
                if (idx >= 0 && state.items.size > idx) {
                    gridState.scrollToItem(idx)
                    withFrameNanos { }
                    withFrameNanos { }
                    runCatching { focusRequester.requestFocus() }
                    viewModel.pendingFocusIndex = -1
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                state = gridState,
                contentPadding = PaddingValues(vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(state.items, key = { _, j -> j.id }) { index, jav ->
                    JavCard(
                        jav = jav,
                        preferZhTitle = preferZhTitle,
                        imageUrl = viewModel.coverUrl(jav.code),
                        onClick = {
                            viewModel.pendingFocusIndex = index
                            onJavClick(jav)
                        },
                        modifier = if (index == viewModel.pendingFocusIndex)
                            Modifier.focusRequester(focusRequester) else Modifier,
                    )
                }
            }
        }
    }
}

// ---------------- 演员页签 ----------------

@Composable
private fun IdolsContent(
    state: JavLibUiState,
    viewModel: JavLibraryViewModel,
    preferChinese: Boolean,
) {
    EntityGrid(
        page = state.idolPage,
        pageReader = { viewModel.uiState.idolPage },
        onLoadMore = viewModel::loadMoreIdols,
        keyOf = { it.id },
    ) { idol ->
        IdolCard(
            idol = idol,
            preferChinese = preferChinese,
            imageUrl = viewModel.idolCoverUrl(idol),
            onClick = { viewModel.filterByIdol(idol, preferChinese) },
        )
    }
}

// ---------------- 片商页签 ----------------

@Composable
private fun StudiosContent(state: JavLibUiState, viewModel: JavLibraryViewModel) {
    EntityGrid(
        page = state.studioPage,
        pageReader = { viewModel.uiState.studioPage },
        onLoadMore = viewModel::loadMoreStudios,
        keyOf = { it.id },
        columns = 4,
    ) { studio ->
        EntityCard(
            title = studio.name,
            subtitle = "${studio.workCount} 部作品",
            imageUrl = studio.sampleCode.takeIf { it.isNotBlank() }
                ?.let { viewModel.coverUrl(it) },
            onClick = { viewModel.filterByStudio(studio) },
        )
    }
}

// ---------------- 收藏夹页签 ----------------

@Composable
private fun FavoritesContent(state: JavLibUiState, viewModel: JavLibraryViewModel) {
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FavoriteEntityType.entries.forEach { entityType ->
                FilterChip(
                    text = entityType.label,
                    selected = state.favoriteEntityType == entityType,
                    onClick = { viewModel.selectFavoriteEntityType(entityType) },
                )
            }
        }
        EntityGrid(
            page = state.favoritesPage,
            pageReader = { viewModel.uiState.favoritesPage },
            onLoadMore = { /* 收藏夹一次取全量，无需翻页 */ },
            keyOf = { "${state.favoriteEntityType.apiEntity}_${it.id}" },
            columns = 4,
        ) { group ->
            EntityCard(
                title = group.name,
                subtitle = "${group.count} ${state.favoriteEntityType.unitLabel}",
                imageUrl = null,
                onClick = { viewModel.openFavoriteGroup(group) },
            )
        }
    }
}

// ---------------- 系列页签 ----------------

@Composable
private fun SeriesContent(
    state: JavLibUiState,
    viewModel: JavLibraryViewModel,
    preferZhName: Boolean,
) {
    EntityGrid(
        page = state.seriesPage,
        pageReader = { viewModel.uiState.seriesPage },
        onLoadMore = viewModel::loadMoreSeries,
        keyOf = { it.id },
        columns = 4,
    ) { series ->
        val studioPrefix = series.studioName.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
        EntityCard(
            title = series.displayName(preferZhName),
            subtitle = "$studioPrefix${series.workCount} 部",
            imageUrl = series.sampleCode.takeIf { it.isNotBlank() }
                ?.let { viewModel.coverUrl(it) },
            onClick = { viewModel.filterBySeries(series, preferZhName) },
        )
    }
}

// ---------------- 共用组件 ----------------

@Composable
private fun <T> EntityGrid(
    page: EntityPage<T>,
    pageReader: () -> EntityPage<T>,
    onLoadMore: () -> Unit,
    keyOf: (T) -> Any,
    columns: Int = 5,
    itemContent: @Composable (T) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val p = pageReader()
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            p.items.isNotEmpty() && lastVisible >= p.items.size - 4
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    when {
        page.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("加载中…", style = MaterialTheme.typography.bodyLarge)
        }
        page.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (page.loaded) "没有内容" else "")
        }
        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            contentPadding = PaddingValues(vertical = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(page.items, key = keyOf) { item ->
                itemContent(item)
            }
        }
    }
}

@Composable
private fun JavCard(
    jav: JavDto,
    preferZhTitle: Boolean,
    imageUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val ratingText = FormatUtils.formatRating(jav.favoriteRating)
    val watchText = FormatUtils.formatWatchTime(jav.watchedMs)
    var focused by remember { mutableStateOf(false) }
    val imageModel = remember(imageUrl) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(360, 540)
            .build()
    }

    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .then(
                if (focused) Modifier.border(2.5.dp, Color.White, RoundedCornerShape(8.dp))
                else Modifier
            ),
    ) {
        Box {
            AsyncImage(
                model = imageModel,
                contentDescription = jav.code,
                contentScale = ContentScale.Crop,
                alignment = FormatUtils.javCoverAlignment(jav.coverCropPosition),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f),
            )
            // 右上角评分/观看时长微标
            if (ratingText.isNotEmpty() || watchText.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (ratingText.isNotEmpty()) {
                        Text(
                            "★$ratingText",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFFD166),
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                    if (watchText.isNotEmpty()) {
                        Text(
                            watchText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        jav.code,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFE94560),
                    )
                    if (jav.isUncensored == true) {
                        Text(
                            "无码",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier
                                .background(Color(0xFF8B2942), RoundedCornerShape(3.dp))
                                .padding(horizontal = 3.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    jav.displayTitle(preferZhTitle),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun IdolCard(
    idol: IdolDto,
    preferChinese: Boolean,
    imageUrl: String?,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val name = idol.displayName(preferChinese)
    val metaSummary = buildList {
        add("${idol.workCount} 部")
        idol.heightCm?.takeIf { it > 0 }?.let { add("${it}cm") }
        FormatUtils.formatCup(idol.cup).takeIf { it.isNotEmpty() }?.let { add("${it}杯") }
    }.joinToString(" · ")
    var focused by remember { mutableStateOf(false) }
    val imageModel = remember(imageUrl) {
        imageUrl?.let { ImageRequest.Builder(context).data(it).size(360, 540).build() }
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .then(
                if (focused) Modifier.border(2.5.dp, Color.White, RoundedCornerShape(8.dp))
                else Modifier
            ),
    ) {
        Column {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    alignment = FormatUtils.idolCoverAlignment(idol.coverCropLeft),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .background(Color(0xFF2A2A3A)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(name.take(1), style = MaterialTheme.typography.headlineLarge)
                }
            }
            Column(Modifier.padding(8.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    metaSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 片商/系列/收藏夹通用卡片：样例封面 + 标题 + 副标题 */
@Composable
private fun EntityCard(
    title: String,
    subtitle: String,
    imageUrl: String?,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val imageModel = remember(imageUrl) {
        imageUrl?.let { ImageRequest.Builder(context).data(it).size(480, 270).build() }
    }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .then(
                if (focused) Modifier.border(2.5.dp, Color.White, RoundedCornerShape(8.dp))
                else Modifier
            ),
    ) {
        Column {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color(0xFF2A2A3A)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(title.take(1), style = MaterialTheme.typography.headlineLarge)
                }
            }
            Column(Modifier.padding(10.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
