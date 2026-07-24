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

/** 播放器偏好独立于会话保存，供播放页的遥控器设置面板使用。 */
class SettingsManager(private val context: Context) {
    private val engineModeKey = stringPreferencesKey("engine_mode")

    @Volatile
    var engineMode: EngineMode = EngineMode.AUTO
        private set

    suspend fun restore() {
        val value = context.settingsDataStore.data.first()[engineModeKey]
        engineMode = value?.let { runCatching { EngineMode.valueOf(it) }.getOrNull() } ?: EngineMode.AUTO
    }

    suspend fun saveEngineMode(mode: EngineMode) {
        engineMode = mode
        context.settingsDataStore.edit { it[engineModeKey] = mode.name }
    }
}
