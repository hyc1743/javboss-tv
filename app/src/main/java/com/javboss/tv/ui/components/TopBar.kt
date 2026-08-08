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
 * [⇄ 页面切换] JavBoss  🔍 [作品 演员 片商 系列] 🎲 🏷 番 ⇅ ⏻
 *
 * 每个功能按钮都是可选的（传 null 则不渲染），
 * 视频墙页只显示前三个，作品库页显示全部。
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
    onTagClick: (() -> Unit)? = null,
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

        // 功能按钮（仅作品库作品页签显示）
        if (onRandomClick != null) FilterChip("🎲", randomActive, onRandomClick)
        if (onTagClick != null) FilterChip("🏷 标签", false, onTagClick)
        if (onPrefixClick != null) FilterChip("番号", false, onPrefixClick)
        if (onSortClick != null) FilterChip("⇅ 排序", false, onSortClick)
        if (onLogout != null) FilterChip("⏻ 退出", false, onLogout)
    }
}
