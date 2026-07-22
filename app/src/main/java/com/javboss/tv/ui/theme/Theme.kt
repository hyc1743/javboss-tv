package com.javboss.tv.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/** 全局正文色：浅灰白，深色背景下保证辨识度 */
val ContentLight = Color(0xFFE9E9F2)

/** 全局背景色：近黑深蓝灰 */
val AppBackground = Color(0xFF0E0E14)

@Composable
fun JavBossTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(),
    ) {
        // tv-material 的 Surface 不像 material3 那样把 LocalContentColor
        // 设为 onSurface，导致根部 Text 默认色仍是黑色（深底上不可见）。
        // 这里显式提供全局内容色，同时铺一层深色背景。
        CompositionLocalProvider(LocalContentColor provides ContentLight) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AppBackground),
            ) {
                content()
            }
        }
    }
}
