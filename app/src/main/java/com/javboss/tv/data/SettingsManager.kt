package com.javboss.tv.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

enum class EngineMode(val label: String, val description: String) {
    AUTO("自动（推荐）", "ExoPlayer 优先，失败自动切 libVLC"),
    EXO("ExoPlayer", "硬解体验最好"),
    VLC("libVLC", "全格式兜底，部分格式会软解"),
}

/**
 * HLS 转码清晰度（对应上游 internal/video/stream/stream.go 的 resolution 参数）。
 * 极米 Z6X 物理分辨率为 1080P，默认选 FULL_HD 可在保证原生清晰度的同时降低 4K 转码与 Wi-Fi 压力。
 */
enum class HlsResolution(val queryValue: String, val label: String) {
    FULL_HD("FULL_HD", "1080P（投影推荐）"),
    ORIGINAL("ORIGINAL", "原画"),
    STANDARD_HD("STANDARD_HD", "720P（流畅）"),
}

/** 播放器偏好独立于会话保存，供播放页的遥控器设置面板使用。 */
class SettingsManager(private val context: Context) {
    private val engineModeKey = stringPreferencesKey("engine_mode")
    private val hlsResolutionKey = stringPreferencesKey("hls_resolution")

    @Volatile
    var engineMode: EngineMode = EngineMode.AUTO
        private set

    @Volatile
    var hlsResolution: HlsResolution = HlsResolution.FULL_HD
        private set

    suspend fun restore() {
        val prefs = context.settingsDataStore.data.first()
        engineMode = prefs[engineModeKey]?.let { runCatching { EngineMode.valueOf(it) }.getOrNull() }
            ?: EngineMode.AUTO
        hlsResolution = prefs[hlsResolutionKey]?.let { runCatching { HlsResolution.valueOf(it) }.getOrNull() }
            ?: HlsResolution.FULL_HD
    }

    suspend fun saveEngineMode(mode: EngineMode) {
        engineMode = mode
        context.settingsDataStore.edit { it[engineModeKey] = mode.name }
    }

    suspend fun saveHlsResolution(resolution: HlsResolution) {
        hlsResolution = resolution
        context.settingsDataStore.edit { it[hlsResolutionKey] = resolution.name }
    }
}
