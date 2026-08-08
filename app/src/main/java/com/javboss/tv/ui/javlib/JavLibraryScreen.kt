package com.javboss.tv.ui.javlib

import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.javboss.tv.data.api.dto.IdolDto
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.ui.components.FilterChip
import com.javboss.tv.ui.components.JavBossTopBar
import com.javboss.tv.ui.components.PrefixPickerOverlay
import com.javboss.tv.ui.components.SearchOverlay
import com.javboss.tv.ui.components.SortChoice
import com.javboss.tv.ui.components.SortPickerOverlay
import com.javboss.tv.ui.components.TagPickerOverlay

/**
 * 作品库（JAV 库）：子页签对齐网页版 JavRoute — 作品/演员/片商/系列。
 * 筛选交互对齐网页版：搜索/标签/番号/排序均为按钮触发的弹出卡片，
 * 不再是常驻标签栏。
 */
@Composable
fun JavLibraryScreen(
    mainTab: Int,
    onMainTabChange: (Int) -> Unit,
    onOpenVideo: (Long, String?) -> Unit,
    onSessionExpired: () -> Unit,
    onLogout: () -> Unit,
    viewModel: JavLibraryViewModel = viewModel(),
) {
    val state = viewModel.uiState

    if (state.sessionExpired) {
        LaunchedEffect(Unit) { onSessionExpired() }
        return
    }

    // 详情页发起的"回作品库筛选"请求（点标签/演员/片商/系列）
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.javboss.tv.JavBossApp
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
    var tagOpen by remember { mutableStateOf(false) }
    var prefixOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }

    val subTabLabels = JavSubTab.entries.map { it.label }
    val isWorks = state.subTab == JavSubTab.WORKS
    val isIdols = state.subTab == JavSubTab.IDOLS

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 16.dp)) {
            JavBossTopBar(
                mainTab = mainTab,
                onMainTabChange = onMainTabChange,
                onSearchClick = { searchOpen = true },
                subTabs = subTabLabels,
                selectedSubTab = JavSubTab.entries.indexOf(state.subTab),
                onSubTabChange = { viewModel.selectSubTab(JavSubTab.entries[it]) },
                randomActive = state.filter.random,
                onRandomClick = if (isWorks) viewModel::toggleRandom else null,
                onTagClick = if (isWorks) ({ tagOpen = true }) else null,
                onPrefixClick = if (isWorks) ({ prefixOpen = true }) else null,
                onSortClick = if (isWorks || isIdols) ({ sortOpen = true }) else null,
                onLogout = onLogout,
            )

            // 实体筛选指示（从演员/片商/系列点进来时）
            if (isWorks && state.filter.hasEntityFilter) {
                Spacer(Modifier.height(10.dp))
                Row {
                    FilterChip(
                        text = "${state.filter.entityLabel} ✕",
                        selected = true,
                        onClick = viewModel::clearEntityFilter,
                    )
                }
            }

            when (state.subTab) {
                JavSubTab.WORKS -> WorksContent(
                    state = state,
                    viewModel = viewModel,
                    onJavClick = { jav ->
                        when {
                            jav.videos.isEmpty() -> Unit
                            jav.videos.size == 1 -> onOpenVideo(jav.videos.first().id, jav.code)
                            else -> pickerTarget = jav
                        }
                    },
                )
                JavSubTab.IDOLS -> IdolsContent(state, viewModel)
                JavSubTab.STUDIOS -> StudiosContent(state, viewModel)
                JavSubTab.SERIES -> SeriesContent(state, viewModel)
                JavSubTab.FAVORITES -> FavoritesContent(state, viewModel)
            }
        }

        // ---- 浮层 ----
        val (searchValue, searchPlaceholder, onSearchChange) = when (state.subTab) {
            JavSubTab.WORKS -> Triple(state.filter.search, "搜索番号 / 标题", viewModel::onSearchChange)
            JavSubTab.IDOLS -> Triple(state.idolSearch, "搜索演员", viewModel::onIdolSearchChange)
            JavSubTab.STUDIOS -> Triple(state.studioSearch, "搜索片商", viewModel::onStudioSearchChange)
            JavSubTab.SERIES -> Triple(state.seriesSearch, "搜索系列", viewModel::onSeriesSearchChange)
            JavSubTab.FAVORITES -> Triple(state.filter.search, "搜索番号 / 标题", viewModel::onSearchChange)
        }
        SearchOverlay(
            visible = searchOpen,
            value = searchValue,
            placeholder = searchPlaceholder,
            onValueChange = onSearchChange,
            onDismiss = { searchOpen = false },
        )

        TagPickerOverlay(
            visible = tagOpen,
            tags = state.tags,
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
                            onOpenVideo(video.id, jav.code)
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
    onJavClick: (JavDto) -> Unit,
) {
    val gridState = rememberLazyGridState()
    // 注意：必须在 derivedStateOf 内部读 viewModel.uiState（快照状态），
    // 否则闭包捕获的是首次组合时的旧实例，瀑布流永远不会触发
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
            // 从详情页返回：滚回并聚焦到之前点开的卡片
            LaunchedEffect(state.items.size) {
                val idx = viewModel.pendingFocusIndex
                if (idx >= 0 && state.items.size > idx) {
                    gridState.scrollToItem(idx)
                    // 等两帧确保目标卡片完成布局再要焦点
                    withFrameNanos { }
                    withFrameNanos { }
                    runCatching { focusRequester.requestFocus() }
                    viewModel.pendingFocusIndex = -1
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                state = gridState,
                contentPadding = PaddingValues(vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(state.items, key = { _, j -> j.id }) { index, jav ->
                    JavCard(
                        jav = jav,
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
private fun IdolsContent(state: JavLibUiState, viewModel: JavLibraryViewModel) {
    EntityGrid(
        page = state.idolPage,
        pageReader = { viewModel.uiState.idolPage },
        onLoadMore = viewModel::loadMoreIdols,
        keyOf = { it.id },
    ) { idol ->
        IdolCard(
            idol = idol,
            imageUrl = viewModel.idolCoverUrl(idol),
            onClick = { viewModel.filterByIdol(idol) },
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
    EntityGrid(
        page = state.favoritesPage,
        pageReader = { viewModel.uiState.favoritesPage },
        onLoadMore = { /* 收藏夹一次取全量，无需翻页 */ },
        keyOf = { it.id },
        columns = 4,
    ) { group ->
        EntityCard(
            title = group.name,
            subtitle = "${group.count} 部作品",
            imageUrl = null,
            onClick = { viewModel.filterByFavoriteGroup(group) },
        )
    }
}

// ---------------- 系列页签 ----------------

@Composable
private fun SeriesContent(state: JavLibUiState, viewModel: JavLibraryViewModel) {
    EntityGrid(
        page = state.seriesPage,
        pageReader = { viewModel.uiState.seriesPage },
        onLoadMore = viewModel::loadMoreSeries,
        keyOf = { it.id },
        columns = 4,
    ) { series ->
        EntityCard(
            title = series.name,
            subtitle = "${series.studioName} · ${series.workCount} 部",
            imageUrl = series.sampleCode.takeIf { it.isNotBlank() }
                ?.let { viewModel.coverUrl(it) },
            onClick = { viewModel.filterBySeries(series) },
        )
    }
}

// ---------------- 共用组件 ----------------

/**
 * 实体列表通用网格：加载态/空态/瀑布翻页。
 * pageReader 必须在 derivedStateOf 内调用（读快照状态），避免闭包捕获旧实例。
 */
@Composable
private fun <T> EntityGrid(
    page: EntityPage<T>,
    pageReader: () -> EntityPage<T>,
    onLoadMore: () -> Unit,
    keyOf: (T) -> Any,
    columns: Int = 6,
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
    imageUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Box {
            AsyncImage(
                model = imageUrl,
                contentDescription = jav.code,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    jav.code,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFE94560),
                )
                Text(
                    jav.title,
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
    imageUrl: String?,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = idol.displayName,
                    contentScale = ContentScale.Crop,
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
                    Text(idol.displayName.take(1), style = MaterialTheme.typography.headlineLarge)
                }
            }
            Column(Modifier.padding(8.dp)) {
                Text(
                    idol.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${idol.workCount} 部作品",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
            }
        }
    }
}

/** 片商/系列通用卡片：样例封面 + 标题 + 副标题 */
@Composable
private fun EntityCard(
    title: String,
    subtitle: String,
    imageUrl: String?,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column {
            if (imageUrl != null) {
                AsyncImage(
                    model = imageUrl,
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
