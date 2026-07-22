package com.javboss.tv.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.ui.components.FilterChip
import com.javboss.tv.ui.components.SlideDownOverlay
import com.javboss.tv.ui.theme.ContentLight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 详情页：布局对齐网页版 JavDetailModal —
 * 左侧封面（可播放）+ 右侧元数据表（识别码/有无码/发行日期/时长/片商/系列）
 * + 演员、标签，下方视频截图横排。
 */
@Composable
fun DetailScreen(
    videoId: Long,
    javCode: String?,
    onPlay: () -> Unit,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
    viewModel: DetailViewModel = viewModel(),
) {
    val state = viewModel.uiState
    var favoriteOpen by remember { mutableStateOf(false) }

    LaunchedEffect(videoId, javCode) { viewModel.load(videoId, javCode) }

    if (state.sessionExpired) {
        LaunchedEffect(Unit) { onSessionExpired() }
        return
    }

    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("加载中…", style = MaterialTheme.typography.bodyLarge)
        }
        state.error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("出错了：${state.error}", color = MaterialTheme.colorScheme.error)
        }
        state.video != null -> {
            val video = state.video
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 48.dp, vertical = 28.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                // 标题栏
                val jav = state.javMeta ?: video.jav
                Text(
                    jav?.code ?: video.filename,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
                jav?.title?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.titleSmall,
                        color = ContentLight.copy(alpha = 0.85f),
                    )
                }
                Spacer(Modifier.height(20.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    // 左：封面 + 播放
                    Card(
                        onClick = onPlay,
                        modifier = Modifier
                            .weight(3f)
                            .aspectRatio(800f / 538f),
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            AsyncImage(
                                model = viewModel.coverUrl(video),
                                contentDescription = jav?.code,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Text(
                                "▶",
                                style = MaterialTheme.typography.displayLarge,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .background(
                                        Color.Black.copy(alpha = 0.45f),
                                        RoundedCornerShape(50),
                                    )
                                    .padding(horizontal = 24.dp, vertical = 4.dp),
                            )
                        }
                    }

                    // 右：元数据 + 演员 + 标签
                    Column(
                        Modifier
                            .weight(2f)
                            .fillMaxHeight(),
                    ) {
                        if (jav != null) {
                            MetaTable(
                                jav = jav,
                                seriesName = state.seriesName,
                                onStudioClick = {
                                    viewModel.requestFilterByStudio()
                                    onBack()
                                },
                                onSeriesClick = if (jav.seriesId != null) ({
                                    viewModel.requestFilterBySeries()
                                    onBack()
                                }) else null,
                            )
                            if (jav.idols.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                Text("演员", style = MaterialTheme.typography.titleSmall, color = Color.White)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    jav.idols.forEach { idol ->
                                        FilterChip(idol.displayName, false, {
                                            viewModel.requestFilterByIdol(idol)
                                            onBack()
                                        })
                                    }
                                }
                            }
                            if (jav.tags.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                Text("标签", style = MaterialTheme.typography.titleSmall, color = Color.White)
                                Spacer(Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(jav.tags, key = { it.id }) { tag ->
                                        FilterChip(tag.name, false, {
                                            viewModel.requestFilterByTag(tag)
                                            onBack()
                                        })
                                    }
                                }
                            }
                        } else {
                            MetaRow("文件名", video.filename)
                            MetaRow("时长", "${video.durationSec / 60} 分钟")
                            MetaRow(
                                "大小",
                                "%.1f GB".format(video.size / 1024.0 / 1024.0 / 1024.0),
                            )
                        }

                        Spacer(Modifier.height(24.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button(onClick = onPlay) { Text("播放") }
                            if (state.javMeta != null) {
                                Button(onClick = {
                                    viewModel.loadFavorites()
                                    favoriteOpen = true
                                }) { Text("收藏") }
                            }
                            Button(onClick = onBack) { Text("返回") }
                        }
                    }
                }

                // 视频截图
                if (state.screenshots.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text("视频截图", style = MaterialTheme.typography.titleSmall, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.screenshots, key = { it.name }) { shot ->
                            Card(onClick = {}) {
                                AsyncImage(
                                    model = viewModel.screenshotUrl(videoId, shot.name),
                                    contentDescription = shot.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(320.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(8.dp)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 收藏夹选择弹窗
    if (favoriteOpen) {
        FavoriteDialog(
            state = viewModel.favoriteState,
            onToggle = viewModel::toggleFavoriteGroup,
            onCreate = viewModel::createFavoriteGroup,
            onSave = {
                viewModel.saveFavorites()
                favoriteOpen = false
            },
            onDismiss = { favoriteOpen = false },
        )
    }
}

/** 收藏夹选择弹窗：列出全部收藏夹（多选），可新建，保存时一次性提交 */
@Composable
private fun FavoriteDialog(
    state: FavoriteUiState,
    onToggle: (Long) -> Unit,
    onCreate: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    var newGroupName by remember { mutableStateOf("") }

    SlideDownOverlay(visible = true, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "收藏到…（已选 ${state.selected.size}）",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.weight(1f))
            FilterChip(
                text = if (state.saving) "保存中…" else if (state.saved) "已保存 ✓" else "保存",
                selected = true,
                onClick = { if (!state.saving) onSave() },
            )
        }
        Spacer(Modifier.height(12.dp))

        if (state.loading) {
            Text("加载收藏夹…", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(220.dp),
            ) {
                gridItems(state.groups, key = { it.id }) { group ->
                    FilterChip(
                        text = "${group.name}(${group.count})",
                        selected = group.id in state.selected,
                        onClick = { onToggle(group.id) },
                    )
                }
            }
            if (state.groups.isEmpty()) {
                Text("还没有收藏夹，先在下方新建一个", style = MaterialTheme.typography.bodyMedium)
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = newGroupName,
                onValueChange = { newGroupName = it },
                placeholder = { androidx.compose.material3.Text("新建收藏夹名称") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = ContentLight,
                    unfocusedTextColor = ContentLight,
                    focusedBorderColor = Color(0xFFE94560),
                    unfocusedBorderColor = Color(0xFF55556A),
                    focusedPlaceholderColor = ContentLight.copy(alpha = 0.35f),
                    unfocusedPlaceholderColor = ContentLight.copy(alpha = 0.35f),
                ),
                modifier = Modifier.width(320.dp),
            )
            FilterChip("新建并选中", false, {
                onCreate(newGroupName)
                newGroupName = ""
            })
        }

        state.error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MetaTable(
    jav: JavDto,
    seriesName: String,
    onStudioClick: () -> Unit,
    onSeriesClick: (() -> Unit)?,
) {
    MetaRow("识别码", jav.code) {
        if (jav.isUncensored) Badge("无码", Color(0xFF8B2942)) else Badge("有码", Color(0xFF2B5A7A))
    }
    MetaRow(
        "发行日期",
        if (jav.releaseUnix > 0)
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(jav.releaseUnix * 1000))
        else "未知",
    )
    MetaRow("时长", if (jav.durationMin > 0) "${jav.durationMin} 分钟" else "未知")
    // 片商/系列可点击：回作品库按对应实体筛选
    Row(
        Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "片商",
            style = MaterialTheme.typography.bodyMedium,
            color = ContentLight.copy(alpha = 0.55f),
            modifier = Modifier.width(72.dp),
        )
        if (jav.studio != null) FilterChip(jav.studio.name, false, onStudioClick)
        else Text("未知", style = MaterialTheme.typography.bodyMedium, color = ContentLight)
    }
    if (seriesName.isNotBlank()) {
        Row(
            Modifier.padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "系列",
                style = MaterialTheme.typography.bodyMedium,
                color = ContentLight.copy(alpha = 0.55f),
                modifier = Modifier.width(72.dp),
            )
            if (onSeriesClick != null) FilterChip(seriesName, false, onSeriesClick)
            else Text(seriesName, style = MaterialTheme.typography.bodyMedium, color = ContentLight)
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        modifier = Modifier
            .background(color, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun MetaRow(label: String, value: String, extra: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = ContentLight.copy(alpha = 0.55f),
            modifier = Modifier.width(72.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, color = ContentLight)
        extra?.invoke()
    }
}
