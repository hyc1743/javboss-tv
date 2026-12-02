package com.javboss.tv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.javboss.tv.data.api.dto.VideoDto
import com.javboss.tv.ui.components.DirectoryPickerOverlay
import com.javboss.tv.ui.components.FilterChip
import com.javboss.tv.ui.components.FormatUtils
import com.javboss.tv.ui.components.JavBossTopBar
import com.javboss.tv.ui.components.SearchOverlay
import com.javboss.tv.ui.components.SortChoice
import com.javboss.tv.ui.components.SortPickerOverlay
import com.javboss.tv.ui.components.VideoTagPickerOverlay
import com.javboss.tv.ui.javlib.JavLibraryScreen

@Composable
fun HomeScreen(
    onVideoClick: (videoId: Long, code: String?, javId: Long, locationId: Long) -> Unit,
    onSessionExpired: () -> Unit,
    onLogout: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state = viewModel.uiState

    if (state.sessionExpired) {
        LaunchedEffect(Unit) { onSessionExpired() }
        return
    }

    // rememberSaveable：导航去详情页再返回时，回到之前的页签而不是重置。
    // 默认 1 = 作品库
    var selectedTab by rememberSaveable { mutableIntStateOf(1) }
    var searchOpen by remember { mutableStateOf(false) }
    var tagOpen by remember { mutableStateOf(false) }
    var directoryOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }

    // 详情页发起筛选请求时，确保首页切到作品库页签（请求由 JavLibraryScreen 应用）
    val app = LocalContext.current.applicationContext as JavBossApp
    val serverConfig = app.container.serverConfig.value
    val pendingFilter = app.container.pendingJavFilter.value
    LaunchedEffect(pendingFilter) {
        if (pendingFilter != null) selectedTab = 1
    }

    Box(Modifier.fillMaxSize()) {
        when (selectedTab) {
            0 -> Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 22.dp)) {
                JavBossTopBar(
                    mainTab = 0,
                    onMainTabChange = { selectedTab = it },
                    onSearchClick = { searchOpen = true },
                    randomActive = state.random,
                    onRandomClick = viewModel::toggleRandom,
                    directoryActive = state.directoryId != null,
                    onDirectoryClick = { directoryOpen = true },
                    hideJavActive = state.hideJav,
                    onHideJavToggle = viewModel::toggleHideJav,
                    tagActive = state.selectedTags.isNotEmpty(),
                    onTagClick = { tagOpen = true },
                    onSortClick = { sortOpen = true },
                    onLogout = onLogout,
                )
                if (state.directoryId != null || state.selectedTags.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.directoryId != null) {
                            FilterChip(
                                text = "目录：${state.directoryLabel} ✕",
                                selected = true,
                                onClick = { viewModel.selectDirectory(null, "") },
                            )
                        }
                        if (state.selectedTags.isNotEmpty()) {
                            FilterChip(
                                text = "标签：${state.selectedTags.joinToString("/")} ✕",
                                selected = true,
                                onClick = viewModel::clearTags,
                            )
                        }
                    }
                }
                VideoWall(
                    state = state,
                    viewModel = viewModel,
                    preferZhTitle = serverConfig.titleTranslationEnabled,
                    onVideoClick = onVideoClick,
                )
            }
            else -> JavLibraryScreen(
                mainTab = 1,
                onMainTabChange = { selectedTab = it },
                onOpenVideo = onVideoClick,
                onSessionExpired = onSessionExpired,
                onLogout = onLogout,
            )
        }

        // 视频墙搜索浮层
        SearchOverlay(
            visible = searchOpen && selectedTab == 0,
            value = state.search,
            placeholder = "搜索文件名",
            onValueChange = viewModel::onSearchChange,
            onDismiss = { searchOpen = false },
        )

        VideoTagPickerOverlay(
            visible = tagOpen && selectedTab == 0,
            tags = state.videoTags,
            categories = state.videoTagCategories,
            selectedNames = state.selectedTags,
            onToggle = viewModel::toggleTag,
            onClearAll = viewModel::clearTags,
            onDismiss = { tagOpen = false },
        )

        DirectoryPickerOverlay(
            visible = directoryOpen && selectedTab == 0,
            directoryPaths = state.directoryPaths,
            directories = state.directories,
            selectedDirectoryId = state.directoryId,
            selectedSubdirectory = state.subdirectory,
            onSelect = viewModel::selectDirectory,
            onDismiss = { directoryOpen = false },
        )

        val videoSortChoices = VideoSort.entries.map { s ->
            val isCurrent = state.sort == s && !state.random
            val asc = if (isCurrent) !state.sortAsc else s.defaultAsc
            SortChoice(
                label = "${s.label}：${if (asc) s.ascLabel else s.descLabel}",
                value = if (asc) s.ascValue else s.descValue,
                isCurrent = isCurrent,
            )
        }
        SortPickerOverlay(
            visible = sortOpen && selectedTab == 0,
            title = "视频排序",
            choices = videoSortChoices,
            onPick = { value ->
                val s = VideoSort.entries.first { value == it.ascValue || value == it.descValue }
                viewModel.setSort(s, value == s.ascValue)
            },
            onDismiss = { sortOpen = false },
        )
    }
}

@Composable
private fun VideoWall(
    state: HomeUiState,
    viewModel: HomeViewModel,
    preferZhTitle: Boolean,
    onVideoClick: (Long, String?, Long, Long) -> Unit,
) {
    val gridState = rememberLazyGridState()
    // 注意：必须在 derivedStateOf 内部读 viewModel.uiState（快照状态），
    // 直接捕获上面的 state 会永远是首次组合时的旧实例，瀑布流不会触发
    val shouldLoadMore by remember {
        derivedStateOf {
            val s = viewModel.uiState
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            s.videos.isNotEmpty() && lastVisible >= s.videos.size - 8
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
        state.videos.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("没有内容")
        }
        else -> {
            val focusRequester = remember { FocusRequester() }
            // 从详情页返回：滚回并聚焦到之前点开的卡片
            LaunchedEffect(state.videos.size) {
                val idx = viewModel.pendingFocusIndex
                if (idx >= 0 && state.videos.size > idx) {
                    gridState.scrollToItem(idx)
                    // 等两帧确保目标卡片完成布局再要焦点
                    withFrameNanos { }
                    withFrameNanos { }
                    runCatching { focusRequester.requestFocus() }
                    viewModel.pendingFocusIndex = -1
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                state = gridState,
                contentPadding = PaddingValues(vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(state.videos, key = { _, v -> v.uniqueKey }) { index, video ->
                    VideoCard(
                        video = video,
                        preferZhTitle = preferZhTitle,
                        imageUrl = viewModel.thumbnailUrl(video.id),
                        onClick = {
                            viewModel.pendingFocusIndex = index
                            onVideoClick(
                                video.id,
                                video.jav?.code,
                                video.jav?.id ?: video.javId ?: 0L,
                                video.locationId,
                            )
                        },
                        modifier = if (index == viewModel.pendingFocusIndex)
                            Modifier.focusRequester(focusRequester) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoCard(
    video: VideoDto,
    preferZhTitle: Boolean,
    imageUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val title = video.displayTitle(preferZhTitle)
    val watchedText = FormatUtils.formatWatchTime(video.watchedMs)
    var focused by remember { mutableStateOf(false) }
    val imageModel = remember(imageUrl) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(480, 270)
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
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            if (watchedText.isNotEmpty()) {
                Text(
                    "已看 $watchedText",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
            // 底部渐变 + 标题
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
                video.jav?.let {
                    Text(
                        it.code,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFE94560),
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
