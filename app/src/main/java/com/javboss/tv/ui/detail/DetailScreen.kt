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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.javboss.tv.JavBossApp
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.ui.components.FilterChip
import com.javboss.tv.ui.components.FormatUtils
import com.javboss.tv.ui.components.SlideDownOverlay
import com.javboss.tv.ui.theme.ContentLight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 详情页：对齐网页版 JavDetailModal（适配 JavBoss v2.1.6+）—
 * 中文译名/原标题、有无码三态徽章、喜爱度评分编辑、观看时长、多文件切换、
 * 演员/片商/系列/简体标签回筛、官方样品图与视频截图（支持全屏预览）。
 */
@Composable
fun DetailScreen(
    videoId: Long,
    javCode: String?,
    javId: Long = 0L,
    locationId: Long = 0L,
    onPlay: (videoId: Long, locationId: Long) -> Unit,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
    viewModel: DetailViewModel = viewModel(),
) {
    val state = viewModel.uiState
    val app = LocalContext.current.applicationContext as JavBossApp
    val serverConfig = app.container.serverConfig.value
    var favoriteOpen by remember { mutableStateOf(false) }
    var ratingOpen by remember { mutableStateOf(false) }
    var previewImageUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(videoId, javCode, javId, locationId) {
        viewModel.load(videoId, javCode, javId, locationId)
    }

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
            val playVideoId = state.selectedVideoId.takeIf { it > 0 } ?: video.id
            val playLocationId = state.selectedLocationId
            val jav = state.javMeta ?: video.jav
            val seriesDisplayName = state.series?.displayName(serverConfig.seriesTranslationEnabled).orEmpty()
            val primaryTitle = jav?.displayTitle(serverConfig.titleTranslationEnabled).orEmpty()
            val secondaryOriginalTitle = if (
                serverConfig.titleTranslationEnabled &&
                jav != null &&
                jav.zhTitle.isNotBlank() &&
                jav.title.isNotBlank() &&
                jav.zhTitle != jav.title
            ) jav.title else ""

            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 48.dp, vertical = 28.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                // 标题栏（识别码 + 译名 + 原标题）
                Text(
                    jav?.code ?: video.filename,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
                if (primaryTitle.isNotBlank()) {
                    Text(
                        primaryTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = ContentLight.copy(alpha = 0.9f),
                    )
                }
                if (secondaryOriginalTitle.isNotBlank()) {
                    Text(
                        secondaryOriginalTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = ContentLight.copy(alpha = 0.55f),
                    )
                }
                Spacer(Modifier.height(20.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    // 左：封面 + 播放
                    Card(
                        onClick = { onPlay(playVideoId, playLocationId) },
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

                    // 右：元数据 + 演员 + 标签 + 操作按钮
                    Column(
                        Modifier
                            .weight(2f)
                            .fillMaxHeight(),
                    ) {
                        if (jav != null) {
                            val watchedMs = jav.watchedMs.takeIf { it > 0 } ?: video.watchedMs
                            MetaTable(
                                jav = jav,
                                watchedMs = watchedMs,
                                seriesName = seriesDisplayName,
                                onStudioClick = {
                                    viewModel.requestFilterByStudio()
                                    onBack()
                                },
                                onSeriesClick = if (jav.seriesId != null || state.series != null) ({
                                    viewModel.requestFilterBySeries(serverConfig.seriesTranslationEnabled)
                                    onBack()
                                }) else null,
                                onRatingClick = if (state.javMeta != null) ({ ratingOpen = true }) else null,
                            )
                            if (jav.idols.isNotEmpty()) {
                                Spacer(Modifier.height(14.dp))
                                Text("演员", style = MaterialTheme.typography.titleSmall, color = Color.White)
                                Spacer(Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(jav.idols, key = { it.id }) { idol ->
                                        FilterChip(
                                            text = idol.displayName(serverConfig.idolPreferChineseName),
                                            selected = false,
                                            onClick = {
                                                viewModel.requestFilterByIdol(idol, serverConfig.idolPreferChineseName)
                                                onBack()
                                            },
                                        )
                                    }
                                }
                            }
                            if (jav.tags.isNotEmpty()) {
                                Spacer(Modifier.height(14.dp))
                                Text("标签", style = MaterialTheme.typography.titleSmall, color = Color.White)
                                Spacer(Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(jav.tags, key = { it.id }) { tag ->
                                        FilterChip(
                                            text = tag.displayName(serverConfig.tagShowSimplified),
                                            selected = false,
                                            onClick = {
                                                viewModel.requestFilterByTag(tag)
                                                onBack()
                                            },
                                        )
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
                            FormatUtils.formatWatchTime(video.watchedMs).takeIf { it.isNotEmpty() }?.let {
                                MetaRow("已观看", it)
                            }
                        }

                        // 多文件/多版本切换
                        val files = state.javMeta?.videos.orEmpty()
                        if (files.size > 1) {
                            Spacer(Modifier.height(14.dp))
                            Text("视频文件 (${files.size})", style = MaterialTheme.typography.titleSmall, color = Color.White)
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(files, key = { it.uniqueKey }) { file ->
                                    val selected = file.id == playVideoId &&
                                        (file.locationId == 0L || file.locationId == playLocationId)
                                    FilterChip(
                                        text = file.filename.ifBlank { "文件 #${file.id}" },
                                        selected = selected,
                                        onClick = { viewModel.selectVideoFile(file) },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(22.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { onPlay(playVideoId, playLocationId) }) { Text("播放") }
                            if (state.javMeta != null) {
                                Button(onClick = {
                                    viewModel.loadFavorites()
                                    favoriteOpen = true
                                }) { Text("收藏") }
                                Button(onClick = { ratingOpen = true }) {
                                    val r = FormatUtils.formatRating(state.javMeta.favoriteRating)
                                    Text(if (r.isNotEmpty()) "★ $r" else "评分")
                                }
                            }
                            Button(onClick = onBack) { Text("返回") }
                        }
                        state.ratingError?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                // 官方样品图（代理经由服务端解码）
                val metaJav = state.javMeta
                if (metaJav != null) {
                    val sampleImages = metaJav.validSampleImages
                    Spacer(Modifier.height(24.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("官方样品图", style = MaterialTheme.typography.titleSmall, color = Color.White)
                        if (sampleImages.isEmpty() && !metaJav.sampleImagesNotFound) {
                            FilterChip(
                                text = if (state.resolvingSamples) "获取中…" else "获取样品图",
                                selected = false,
                                onClick = viewModel::resolveSampleImages,
                            )
                        } else if (metaJav.sampleImagesNotFound) {
                            Text(
                                "暂无样品图",
                                style = MaterialTheme.typography.bodySmall,
                                color = ContentLight.copy(alpha = 0.5f),
                            )
                        }
                        state.sampleError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (sampleImages.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(sampleImages, key = { idx, _ -> "sample_${metaJav.id}_$idx" }) { index, _ ->
                                Card(
                                    onClick = {
                                        previewImageUrl = viewModel.sampleImageUrl(metaJav.id, index, "detail")
                                    },
                                ) {
                                    AsyncImage(
                                        model = viewModel.sampleImageUrl(metaJav.id, index, "thumbnail"),
                                        contentDescription = "样品图 ${index + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(240.dp)
                                            .aspectRatio(16f / 10f)
                                            .clip(RoundedCornerShape(8.dp)),
                                    )
                                }
                            }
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
                            val shotUrl = viewModel.screenshotUrl(playVideoId, shot.name)
                            Card(onClick = { previewImageUrl = shotUrl }) {
                                AsyncImage(
                                    model = shotUrl,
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

    // 喜爱度评分选择浮层
    if (ratingOpen && state.javMeta != null) {
        RatingPickerOverlay(
            currentRating = state.javMeta.favoriteRating,
            saving = state.savingRating,
            onPick = { rating ->
                viewModel.updateFavoriteRating(rating)
                ratingOpen = false
            },
            onDismiss = { ratingOpen = false },
        )
    }

    // 大图预览弹窗（点击样品图或视频截图）
    previewImageUrl?.let { url ->
        Dialog(
            onDismissRequest = { previewImageUrl = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "图片预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Button(
                    onClick = { previewImageUrl = null },
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Text("关闭")
                }
            }
        }
    }
}

@Composable
private fun RatingPickerOverlay(
    currentRating: Double,
    saving: Boolean,
    onPick: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5, 4.0, 4.5, 5.0)
    SlideDownOverlay(visible = true, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (saving) "保存评分中…" else "设置喜爱度评分",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.weight(1f))
            FilterChip("关闭", false, onDismiss)
        }
        Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 110.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(160.dp),
        ) {
            gridItems(options, key = { it }) { score ->
                val label = if (score == 0.0) "清除评分" else "★ ${FormatUtils.formatRating(score)}"
                FilterChip(
                    text = label,
                    selected = kotlin.math.abs(currentRating - score) < 0.01,
                    onClick = { onPick(score) },
                )
            }
        }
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
    watchedMs: Long,
    seriesName: String,
    onStudioClick: () -> Unit,
    onSeriesClick: (() -> Unit)?,
    onRatingClick: (() -> Unit)?,
) {
    MetaRow("识别码", jav.code) {
        when (jav.isUncensored) {
            true -> Badge("无码", Color(0xFF8B2942))
            false -> Badge("有码", Color(0xFF2B5A7A))
            null -> Badge("未知", Color(0xFF4A4A5A))
        }
    }
    MetaRow(
        "发行日期",
        if (jav.releaseUnix > 0)
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(jav.releaseUnix * 1000))
        else "未知",
    )
    MetaRow("时长", if (jav.durationMin > 0) "${jav.durationMin} 分钟" else "未知")
    FormatUtils.formatWatchTime(watchedMs).takeIf { it.isNotEmpty() }?.let {
        MetaRow("观看时长", it)
    }
    val ratingText = FormatUtils.formatRating(jav.favoriteRating)
    if (ratingText.isNotEmpty() || onRatingClick != null) {
        Row(
            Modifier.padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "喜爱度",
                style = MaterialTheme.typography.bodyMedium,
                color = ContentLight.copy(alpha = 0.55f),
                modifier = Modifier.width(72.dp),
            )
            val label = if (ratingText.isNotEmpty()) "★ $ratingText / 5" else "未评分"
            if (onRatingClick != null) FilterChip(label, ratingText.isNotEmpty(), onRatingClick)
            else Text(label, style = MaterialTheme.typography.bodyMedium, color = ContentLight)
        }
    }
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
