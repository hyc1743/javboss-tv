package com.javboss.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private val Accent = Color(0xFFE94560)
private val ChipSelectedBg = Color(0xFF5A1E2E)
private val ChipBg = Color(0xFF23232F)

/** 遥控器友好的筛选 Chip：聚焦时高亮白边（暗室投影场景一眼定位焦点），选中时玫红高亮 */
@Composable
fun FilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        focused -> Color.White
        selected -> Accent
        else -> Color.Transparent
    }
    val borderWidth = if (focused || selected) 2.dp else 1.dp

    Card(
        onClick = onClick,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
    ) {
        Box(
            Modifier
                .background(
                    if (selected) ChipSelectedBg else ChipBg,
                    RoundedCornerShape(6.dp),
                )
                .border(
                    width = borderWidth,
                    color = borderColor,
                    shape = RoundedCornerShape(6.dp),
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = if (focused || selected) Color.White else Color(0xFFB8B8C8),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
