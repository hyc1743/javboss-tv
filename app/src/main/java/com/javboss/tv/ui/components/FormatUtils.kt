package com.javboss.tv.ui.components

import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import kotlin.math.roundToInt

/**
 * 封面裁剪与元数据格式化工具，对齐 JavBoss v2.x 前端展示规则。
 */
object FormatUtils {
    private const val IDOL_MAX_CROP_LEFT = 0.53

    fun javCoverHorizontalBias(coverCropPosition: Double): Float {
        val pos = if (coverCropPosition.isFinite()) coverCropPosition.coerceIn(0.0, 1.0) else 1.0
        return (pos * 2.0 - 1.0).toFloat()
    }

    fun idolCoverHorizontalBias(coverCropLeft: Double): Float {
        val left = if (coverCropLeft.isFinite()) coverCropLeft.coerceIn(0.0, 1.0) else IDOL_MAX_CROP_LEFT
        val pos = (left / IDOL_MAX_CROP_LEFT).coerceIn(0.0, 1.0)
        return (pos * 2.0 - 1.0).toFloat()
    }

    fun javCoverAlignment(coverCropPosition: Double): Alignment =
        BiasAlignment(horizontalBias = javCoverHorizontalBias(coverCropPosition), verticalBias = 0f)

    fun idolCoverAlignment(coverCropLeft: Double): Alignment =
        BiasAlignment(horizontalBias = idolCoverHorizontalBias(coverCropLeft), verticalBias = 0f)

    fun formatWatchTime(watchedMs: Long): String {
        if (watchedMs <= 0L) return ""
        val totalSeconds = watchedMs / 1000L
        if (totalSeconds < 60L) return "<1 分钟"
        val totalMinutes = totalSeconds / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0 && minutes > 0 -> "${hours}小时${minutes}分"
            hours > 0 -> "${hours}小时"
            else -> "${totalMinutes}分钟"
        }
    }

    fun formatRating(rating: Double): String {
        if (!rating.isFinite() || rating <= 0.0) return ""
        val halfSteps = (rating * 2.0).roundToInt() / 2.0
        return if (halfSteps % 1.0 == 0.0) halfSteps.toInt().toString() else "%.1f".format(halfSteps)
    }

    fun formatCup(cup: Int?): String {
        if (cup == null || cup !in 1..26) return ""
        return ('A' + (cup - 1)).toString()
    }
}
