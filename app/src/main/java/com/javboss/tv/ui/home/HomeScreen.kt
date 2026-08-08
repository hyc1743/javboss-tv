package com.javboss.tv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import com.javboss.tv.data.api.dto.VideoDto
import com.javboss.tv.ui.components.JavBossTopBar
import com.javboss.tv.ui.components.SearchOverlay
import com.javboss.tv.ui.javlib.JavLibraryScreen

@Composable
fun HomeScreen(
    onVideoClick: (Long, String?) -> Unit,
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

    // 详情页发起筛选请求时，确保首页切到作品库页签（请求由 JavLibraryScreen 应用）
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.javboss.tv.JavBossApp
    val pendingFilter = app.container.pendingJavFilter.value
    LaunchedEffect(pendingFilter) {
        if (pendingFilter != null) selectedTab = 1
    }

    Box(Modifier.fillMaxSize()) {
        when (selectedTab) {
            0 -> Column(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 16.dp)) {
                JavBossTopBar(
                    mainTab = 0,
                    onMainTabChange = { selectedTab = it },
                    onSearchClick = { searchOpen = true },
                    onLogout = onLogout,
                )
                VideoWall(
                    state = state,
                    viewModel = viewModel,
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
            placeholder = "搜索番号 / 标题 / 文件名",
            onValueChange = viewModel::onSearchChange,
            onDismiss = { searchOpen = false },
        )
    }
}

@Composable
private fun VideoWall(
    state: HomeUiState,
    viewModel: HomeViewModel,
    onVideoClick: (Long, String?) -> Unit,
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
                columns = GridCells.Fixed(5),
                state = gridState,
                contentPadding = PaddingValues(vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(state.videos, key = { _, v -> v.id }) { index, video ->
                    VideoCard(
                        video = video,
                        imageUrl = viewModel.thumbnailUrl(video.id),
                        onClick = {
                            viewModel.pendingFocusIndex = index
                            onVideoClick(video.id, video.jav?.code)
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
    imageUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Box {
            AsyncImage(
                model = imageUrl,
                contentDescription = video.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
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
                    video.displayTitle,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
