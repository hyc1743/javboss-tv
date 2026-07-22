package com.javboss.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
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
import com.javboss.tv.data.api.dto.PrefixDto
import com.javboss.tv.data.api.dto.TagDto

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

/** 标签选择浮层：全量标签网格，多选，太高时可向下滚动 */
@Composable
fun TagPickerOverlay(
    visible: Boolean,
    tags: List<TagDto>,
    selectedIds: Set<Long>,
    onToggle: (Long) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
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
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            items(tags.size, key = { tags[it].id }) { i ->
                val tag = tags[i]
                FilterChip(
                    text = if (tag.count > 0) "${tag.name}(${tag.count})" else tag.name,
                    selected = tag.id in selectedIds,
                    onClick = { onToggle(tag.id) },
                )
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
        Text("选择番号前缀", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            items(prefixes.size, key = { "${it}-${prefixes[it].prefix}-${prefixes[it].studioId}" }) { i ->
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

/** 排序选择项：label 已含方向说明（如 "加入时间：远→近"） */
data class SortChoice(
    val label: String,
    val value: String,
    val isCurrent: Boolean,
)

/** 排序浮层：每种方式一行；当前生效的方式显示点击后切换到的反向 */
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            choices.forEach { choice ->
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
