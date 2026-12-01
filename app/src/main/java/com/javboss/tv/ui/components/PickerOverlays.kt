package com.javboss.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.javboss.tv.data.IdolProfileFilter
import com.javboss.tv.data.IdolRange
import com.javboss.tv.data.api.dto.PrefixDto
import com.javboss.tv.data.api.dto.TagCategoryDto
import com.javboss.tv.data.api.dto.TagDto
import com.javboss.tv.data.api.dto.VideoDirectoryDto

/**
 * 从顶部下滑的浮层容器：半透明背板 + 顶部卡片，返回键/点背板关闭。
 * 用 Dialog 承载 —— 独立窗口可以把焦点关在浮层内部，
 * 否则 D-pad 会从浮层"漏"到背景页面上（实测会误触背景按钮）。
 */
@Composable
fun SlideDownOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!visible) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // 进入动画：先以不可见组合，下一帧再滑入
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }

        Box(Modifier.fillMaxSize()) {
            // 背板：只做视觉压暗，不设 clickable ——
            // 否则它会成为全屏可聚焦元素，初始焦点落在上面，
            // D-pad 被它"吸住"，按确认还会误触发关闭。
            // 关闭交给 Dialog 的返回键处理和卡片内的"完成"按钮。
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f)),
            )
            AnimatedVisibility(
                visible = shown,
                enter = slideInVertically { -it },
                exit = slideOutVertically { -it },
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 800.dp)
                        .background(Color(0xFF16161F), RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                        .padding(horizontal = 48.dp, vertical = 20.dp),
                ) {
                    content()
                }
            }
        }
    }
}

/** 搜索浮层：弹出即选中输入框并弹键盘 */
@Composable
fun SearchOverlay(
    visible: Boolean,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    SlideDownOverlay(visible = visible, onDismiss = onDismiss) {
        val focusRequester = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current

        Text("搜索", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { androidx.compose.material3.Text(placeholder) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                onDismiss()
            }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
        )
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
}

/** 标签选择浮层：支持标签分类切换 + 简体优先显示 + 多选 */
@Composable
fun TagPickerOverlay(
    visible: Boolean,
    tags: List<TagDto>,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
    categories: List<TagCategoryDto> = emptyList(),
    preferSimplified: Boolean = true,
) {
    // null = 全部，-1L = 未分类，>0 = 指定分类 ID
    var selectedCategoryId by remember(visible) { mutableStateOf<Long?>(null) }

    val filteredTags = remember(tags, selectedCategoryId) {
        when (selectedCategoryId) {
            null -> tags
            -1L -> tags.filter { it.categoryId == null }
            else -> tags.filter { it.categoryId == selectedCategoryId }
        }
    }
    val hasUncategorized = remember(tags) { tags.any { it.categoryId == null } }

    SlideDownOverlay(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "选择标签（已选 ${selectedIds.size}）",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.weight(1f))
            FilterChip("清除全部", false, onClearAll)
            Spacer(Modifier.width(8.dp))
            FilterChip("完成", true, onDismiss)
        }
        if (categories.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip("全部", selectedCategoryId == null, { selectedCategoryId = null })
                categories.forEach { cat ->
                    FilterChip(
                        text = cat.name,
                        selected = selectedCategoryId == cat.id,
                        onClick = { selectedCategoryId = cat.id },
                    )
                }
                if (hasUncategorized) {
                    FilterChip("未分类", selectedCategoryId == -1L, { selectedCategoryId = -1L })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = Modifier.heightIn(max = 460.dp),
        ) {
            items(filteredTags.size, key = { filteredTags[it].id }) { i ->
                val tag = filteredTags[i]
                val name = tag.displayName(preferSimplified)
                FilterChip(
                    text = if (tag.count > 0) "$name(${tag.count})" else name,
                    selected = tag.id in selectedIds,
                    onClick = { onToggle(tag.id) },
                )
            }
        }
    }
}

/** 视频标签选择浮层（按标签名筛选，适配 /videos?tags=name1,name2） */
@Composable
fun VideoTagPickerOverlay(
    visible: Boolean,
    tags: List<TagDto>,
    selectedNames: Set<String>,
    onToggle: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
    categories: List<TagCategoryDto> = emptyList(),
) {
    var selectedCategoryId by remember(visible) { mutableStateOf<Long?>(null) }
    val filteredTags = remember(tags, selectedCategoryId) {
        when (selectedCategoryId) {
            null -> tags
            -1L -> tags.filter { it.categoryId == null }
            else -> tags.filter { it.categoryId == selectedCategoryId }
        }
    }
    val hasUncategorized = remember(tags) { tags.any { it.categoryId == null } }

    SlideDownOverlay(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("视频标签（已选 ${selectedNames.size}）", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            FilterChip("清除全部", false, onClearAll)
            Spacer(Modifier.width(8.dp))
            FilterChip("完成", true, onDismiss)
        }
        if (categories.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip("全部", selectedCategoryId == null, { selectedCategoryId = null })
                categories.forEach { cat ->
                    FilterChip(cat.name, selectedCategoryId == cat.id, { selectedCategoryId = cat.id })
                }
                if (hasUncategorized) {
                    FilterChip("未分类", selectedCategoryId == -1L, { selectedCategoryId = -1L })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (filteredTags.isEmpty()) {
            Text("暂无视频标签", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier.heightIn(max = 460.dp),
            ) {
                items(filteredTags.size, key = { filteredTags[it].id }) { i ->
                    val tag = filteredTags[i]
                    FilterChip(
                        text = if (tag.count > 0) "${tag.name}(${tag.count})" else tag.name,
                        selected = tag.name in selectedNames,
                        onClick = { onToggle(tag.name) },
                    )
                }
            }
        }
    }
}

/** 番号前缀选择浮层：单选，点选即关闭 */
@Composable
fun PrefixPickerOverlay(
    visible: Boolean,
    prefixes: List<PrefixDto>,
    selectedPrefix: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    SlideDownOverlay(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("选择番号前缀", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            if (selectedPrefix.isNotBlank()) {
                FilterChip("清除选择", false, {
                    onSelect(selectedPrefix)
                    onDismiss()
                })
                Spacer(Modifier.width(8.dp))
            }
            FilterChip("完成", true, onDismiss)
        }
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = Modifier.heightIn(max = 460.dp),
        ) {
            items(prefixes.size, key = { "${it}-${prefixes[it].prefix}-${prefixes[it].studioId ?: 0}" }) { i ->
                val p = prefixes[i]
                FilterChip(
                    text = "${p.prefix}(${p.workCount})",
                    selected = selectedPrefix == p.prefix,
                    onClick = {
                        onSelect(p.prefix)
                        onDismiss()
                    },
                )
            }
        }
    }
}

/** 作品高级筛选浮层（对齐 JavBoss v2.1.6+：影片类型 / 演员人数 / 喜爱度） */
@Composable
fun JavFilterOverlay(
    visible: Boolean,
    movieType: String,
    actorCounts: Set<Int>,
    favoriteRatingMin: Double?,
    onSelectMovieType: (String) -> Unit,
    onToggleActorCount: (Int) -> Unit,
    onSelectMinRating: (Double?) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    SlideDownOverlay(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("作品筛选", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            FilterChip("清除筛选", false, onClearAll)
            Spacer(Modifier.width(8.dp))
            FilterChip("完成", true, onDismiss)
        }
        Spacer(Modifier.height(16.dp))

        Text("影片类型", style = MaterialTheme.typography.labelLarge, color = Color(0xFFB8B8C8))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "" to "全部",
                "censored" to "有码",
                "uncensored" to "无码",
                "unknown" to "未知",
            ).forEach { (value, label) ->
                FilterChip(label, movieType == value, { onSelectMovieType(value) })
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("演员人数（可多选）", style = MaterialTheme.typography.labelLarge, color = Color(0xFFB8B8C8))
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                1 to "单体 (1人)",
                2 to "2人",
                3 to "3人",
                4 to "4人",
                5 to "5人",
                0 to "无演员",
            ).forEach { (count, label) ->
                FilterChip(label, count in actorCounts, { onToggleActorCount(count) })
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("喜爱度评分", style = MaterialTheme.typography.labelLarge, color = Color(0xFFB8B8C8))
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf<Pair<Double?, String>>(
                null to "全部",
                2.0 to "≥ 2.0 ★",
                3.0 to "≥ 3.0 ★",
                3.5 to "≥ 3.5 ★",
                4.0 to "≥ 4.0 ★",
                4.5 to "≥ 4.5 ★",
                5.0 to "5.0 ★",
            ).forEach { (minRating, label) ->
                FilterChip(label, favoriteRatingMin == minRating, { onSelectMinRating(minRating) })
            }
        }
    }
}

private data class IdolFilterSpec(
    val label: String,
    val min: Int,
    val max: Int,
    val defaultMin: Int,
    val defaultMax: Int,
    val step: Int,
    val formatValue: (Int) -> String,
    val getter: (IdolProfileFilter) -> IdolRange?,
    val setter: (IdolProfileFilter, IdolRange?) -> IdolProfileFilter,
)

private val idolFilterSpecs = listOf(
    IdolFilterSpec("身高", 130, 190, 155, 175, 5, { "${it}cm" }, { it.height }, { f, r -> f.copy(height = r) }),
    IdolFilterSpec("年龄", 18, 60, 18, 30, 2, { "${it}岁" }, { it.age }, { f, r -> f.copy(age = r) }),
    IdolFilterSpec("罩杯", 1, 11, 4, 11, 1, { FormatUtils.formatCup(it) }, { it.cup }, { f, r -> f.copy(cup = r) }),
    IdolFilterSpec("胸围", 60, 130, 85, 110, 5, { "${it}cm" }, { it.bust }, { f, r -> f.copy(bust = r) }),
    IdolFilterSpec("腰围", 45, 100, 50, 65, 5, { "${it}cm" }, { it.waist }, { f, r -> f.copy(waist = r) }),
    IdolFilterSpec("臀围", 65, 130, 85, 105, 5, { "${it}cm" }, { it.hips }, { f, r -> f.copy(hips = r) }),
)

/** 演员身材范围筛选浮层（对齐 JavBoss v2.0.2+ /jav/idols 范围筛选） */
@Composable
fun IdolFilterOverlay(
    visible: Boolean,
    filter: IdolProfileFilter,
    onChange: (IdolProfileFilter) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    SlideDownOverlay(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("演员身材筛选", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            FilterChip("清除全部", false, onClearAll)
            Spacer(Modifier.width(8.dp))
            FilterChip("完成", true, onDismiss)
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            idolFilterSpecs.forEach { spec ->
                val current = spec.getter(filter)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilterChip(
                        text = if (current == null) "${spec.label}：不限"
                        else "${spec.label}：${spec.formatValue(current.min)}–${spec.formatValue(current.max)}",
                        selected = current != null,
                        onClick = {
                            val next = if (current == null) IdolRange(spec.defaultMin, spec.defaultMax) else null
                            onChange(spec.setter(filter, next))
                        },
                    )
                    if (current != null) {
                        FilterChip("下限 -", false, {
                            val nextMin = (current.min - spec.step).coerceAtLeast(spec.min)
                            onChange(spec.setter(filter, current.copy(min = nextMin)))
                        })
                        FilterChip("下限 +", false, {
                            val nextMin = (current.min + spec.step).coerceAtMost(current.max)
                            onChange(spec.setter(filter, current.copy(min = nextMin)))
                        })
                        FilterChip("上限 -", false, {
                            val nextMax = (current.max - spec.step).coerceAtLeast(current.min)
                            onChange(spec.setter(filter, current.copy(max = nextMax)))
                        })
                        FilterChip("上限 +", false, {
                            val nextMax = (current.max + spec.step).coerceAtMost(spec.max)
                            onChange(spec.setter(filter, current.copy(max = nextMax)))
                        })
                    }
                }
            }
        }
    }
}

/** 视频目录/子目录选择浮层（对齐 JavBoss v2.1.4+ /videos/directories） */
@Composable
fun DirectoryPickerOverlay(
    visible: Boolean,
    directoryPaths: Map<String, String>,
    directories: List<VideoDirectoryDto>,
    selectedDirectoryId: Long?,
    selectedSubdirectory: String,
    onSelect: (Long?, String) -> Unit,
    onDismiss: () -> Unit,
) {
    SlideDownOverlay(visible = visible, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("按目录浏览", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            FilterChip("全部目录", selectedDirectoryId == null, {
                onSelect(null, "")
                onDismiss()
            })
            Spacer(Modifier.width(8.dp))
            FilterChip("完成", true, onDismiss)
        }
        Spacer(Modifier.height(12.dp))
        if (directories.isEmpty()) {
            Text("暂无索引目录", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 460.dp),
            ) {
                items(
                    items = directories,
                    key = { "${it.directoryId}:${it.path}" },
                ) { dir ->
                    val rootName = directoryPaths[dir.directoryId.toString()]
                        ?.trimEnd('/', '\\')
                        ?.substringAfterLast('/')
                        ?.substringAfterLast('\\')
                        ?.ifBlank { "目录 #${dir.directoryId}" }
                        ?: "目录 #${dir.directoryId}"
                    val displayPath = if (dir.path.isBlank() || dir.path == ".") rootName else "$rootName / ${dir.path}"
                    val sub = if (dir.path == ".") "" else dir.path
                    val selected = selectedDirectoryId == dir.directoryId && selectedSubdirectory == sub
                    val countSuffix = if (dir.videoCount > 0) " (${dir.videoCount})" else ""
                    FilterChip(
                        text = "$displayPath$countSuffix",
                        selected = selected,
                        onClick = {
                            onSelect(dir.directoryId, sub)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

/** 排序选择项：label 已含方向说明（如 "加入时间：远→近"） */
data class SortChoice(
    val label: String,
    val value: String,
    val isCurrent: Boolean,
)

/** 排序浮层：网格自适应换行，支持 6~8 项排序选项且遥控器友好 */
@Composable
fun SortPickerOverlay(
    visible: Boolean,
    title: String,
    choices: List<SortChoice>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    SlideDownOverlay(visible = visible, onDismiss = onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 180.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = Modifier.heightIn(max = 360.dp),
        ) {
            items(choices.size, key = { choices[it].value }) { i ->
                val choice = choices[i]
                FilterChip(
                    text = if (choice.isCurrent) "✓ ${choice.label}" else choice.label,
                    selected = choice.isCurrent,
                    onClick = {
                        onPick(choice.value)
                        onDismiss()
                    },
                )
            }
        }
    }
}
