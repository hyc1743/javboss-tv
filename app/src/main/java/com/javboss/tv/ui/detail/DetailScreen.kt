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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
                            MetaTable(jav, state.seriesName)
                            if (jav.idols.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                Text("演员", style = MaterialTheme.typography.titleSmall, color = Color.White)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    jav.idols.forEach { idol ->
                                        FilterChip(idol.displayName, false, {})
                                    }
                                }
                            }
                            if (jav.tags.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                Text("标签", style = MaterialTheme.typography.titleSmall, color = Color.White)
                                Spacer(Modifier.height(6.dp))
                                // 标签较多时用流式横排（可滚动区域高度有限，两行内展示主要的）
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(jav.tags, key = { it.id }) { tag ->
                                        FilterChip(tag.name, false, {})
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
}

@Composable
private fun MetaTable(jav: JavDto, seriesName: String) {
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
    MetaRow("片商", jav.studio?.name ?: "未知")
    if (seriesName.isNotBlank()) MetaRow("系列", seriesName)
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
