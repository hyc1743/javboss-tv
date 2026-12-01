package com.javboss.tv.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * 统一顶排（参考网页版 TopBar 的单排排布）：
 * [⇄ 页面切换] JavBoss  🔍 [子页签] 🎲 筛选/目录/标签/番号/隐藏JAV/排序 ⏻
 *
 * 每个功能按钮都是可选的（传 null 则不渲染），按页面与子页签灵活组合。
 */
@Composable
fun JavBossTopBar(
    mainTab: Int,
    onMainTabChange: (Int) -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
    subTabs: List<String> = emptyList(),
    selectedSubTab: Int = -1,
    onSubTabChange: (Int) -> Unit = {},
    randomActive: Boolean = false,
    onRandomClick: (() -> Unit)? = null,
    filterActive: Boolean = false,
    filterLabel: String = "筛选",
    onFilterClick: (() -> Unit)? = null,
    directoryActive: Boolean = false,
    onDirectoryClick: (() -> Unit)? = null,
    hideJavActive: Boolean = false,
    onHideJavToggle: (() -> Unit)? = null,
    tagActive: Boolean = false,
    onTagClick: (() -> Unit)? = null,
    prefixActive: Boolean = false,
    onPrefixClick: (() -> Unit)? = null,
    onSortClick: (() -> Unit)? = null,
    onLogout: (() -> Unit)? = null,
) {
    Row(
        // 窄屏（手机/小电视）下按钮可能超出宽度，横向可滚保证全部可达
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 页面切换：单按钮，显示当前页，点击切到另一页
        FilterChip(
            text = if (mainTab == 0) "⇄ 视频墙" else "⇄ 作品库",
            selected = false,
            onClick = { onMainTabChange(if (mainTab == 0) 1 else 0) },
        )

        // Logo
        Text(
            "JavBoss",
            style = MaterialTheme.typography.titleLarge,
            color = Color(0xFFE94560),
            modifier = Modifier.width(110.dp),
        )

        // 搜索（图标按钮，点击弹出搜索浮层）
        FilterChip("🔍 搜索", false, onSearchClick)

        Spacer(Modifier.weight(1f))

        // 作品库子页签
        subTabs.forEachIndexed { index, label ->
            FilterChip(label, selectedSubTab == index, { onSubTabChange(index) })
        }

        // 功能按钮
        if (onRandomClick != null) FilterChip("🎲", randomActive, onRandomClick)
        if (onDirectoryClick != null) FilterChip("📁 目录", directoryActive, onDirectoryClick)
        if (onHideJavToggle != null) FilterChip("隐藏JAV", hideJavActive, onHideJavToggle)
        if (onFilterClick != null) FilterChip(filterLabel, filterActive, onFilterClick)
        if (onTagClick != null) FilterChip("🏷 标签", tagActive, onTagClick)
        if (onPrefixClick != null) FilterChip("番号", prefixActive, onPrefixClick)
        if (onSortClick != null) FilterChip("⇅ 排序", false, onSortClick)
        if (onLogout != null) FilterChip("⏻ 退出", false, onLogout)
    }
}
