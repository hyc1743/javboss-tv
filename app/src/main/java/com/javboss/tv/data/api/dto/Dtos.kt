package com.javboss.tv.data.api.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 与服务端 Gin API 对应的 DTO（适配 JavBoss v2.1.6+ / main）。
 * Json 配置开启了 ignoreUnknownKeys 和 coerceInputValues，
 * 所有字段都给默认值或可空，保证新旧服务端版本向前/向后兼容。
 */

@Serializable
data class AuthStatusResponse(
    val authenticated: Boolean = false,
)

@Serializable
data class LoginRequest(
    val password: String,
)

@Serializable
data class LoginResponse(
    val authenticated: Boolean = false,
)

@Serializable
data class ApiErrorResponse(
    @SerialName("error_zh") val errorZh: String = "",
    @SerialName("error_en") val errorEn: String = "",
) {
    val displayMessage: String get() = errorZh.ifBlank { errorEn.ifBlank { "请求失败" } }
}

/** 服务端 /config 返回的显示与功能偏好封装 */
data class ServerConfig(
    val appVersion: String = "",
    val titleTranslationEnabled: Boolean = true,
    val seriesTranslationEnabled: Boolean = true,
    val idolPreferChineseName: Boolean = true,
    val tagShowSimplified: Boolean = true,
    val subtitleAutoDownload: Boolean = false,
    val javCardPortrait: Boolean = false,
    val videoHideJav: Boolean = false,
) {
    companion object {
        fun fromMap(raw: Map<String, String>): ServerConfig {
            fun bool(key: String, default: Boolean): Boolean =
                when (raw[key]?.trim()?.lowercase()) {
                    "true", "1", "yes" -> true
                    "false", "0", "no" -> false
                    else -> default
                }

            return ServerConfig(
                appVersion = raw["app_version"].orEmpty().trim(),
                titleTranslationEnabled = bool("jav_title_translation_enabled", true),
                seriesTranslationEnabled = bool("jav_series_translation_enabled", true),
                idolPreferChineseName = bool("jav_idol_prefer_chinese_name", true),
                tagShowSimplified = bool("jav_tag_show_simplified", true),
                subtitleAutoDownload = bool("subtitle_auto_download", false),
                javCardPortrait = bool("jav_card_portrait", false),
                videoHideJav = bool("video_hide_jav", false),
            )
        }
    }
}

@Serializable
data class VideoListResponse(
    val items: List<VideoDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class SubtitleSettingsDto(
    @SerialName("offset_ms") val offsetMs: Long = 0,
    val track: String = "",
)

@Serializable
data class SubtitleSettingsPatchRequest(
    @SerialName("offset_ms") val offsetMs: Long? = null,
    val track: String? = null,
)

@Serializable
data class SubtitleResolveRequest(
    @SerialName("location_id") val locationId: Long,
    val format: String,
    val manual: Boolean,
    @SerialName("download_only") val downloadOnly: Boolean,
    @SerialName("cache_only") val cacheOnly: Boolean,
)

@Serializable
data class PlaybackSessionRequest(
    @SerialName("location_id") val locationId: Long,
)

@Serializable
data class PlaybackSessionResponse(
    @SerialName("session_id") val sessionId: String = "",
)

@Serializable
data class PlaybackCheckpointRequest(
    @SerialName("watched_ms") val watchedMs: Long,
)

@Serializable
data class VideoLocationDto(
    val id: Long = 0,
    @SerialName("video_id") val videoId: Long = 0,
    @SerialName("directory_id") val directoryId: Long = 0,
    @SerialName("relative_path") val relativePath: String = "",
    val filename: String = "",
    @SerialName("jav_id") val javId: Long? = null,
)

@Serializable
data class VideoDto(
    val id: Long = 0,
    @SerialName("location_id") val locationId: Long = 0,
    @SerialName("directory_id") val directoryId: Long = 0,
    val path: String = "",
    val filename: String = "",
    val size: Long = 0,
    @SerialName("duration_sec") val durationSec: Long = 0,
    @SerialName("play_count") val playCount: Long = 0,
    @SerialName("watched_ms") val watchedMs: Long = 0,
    @SerialName("cover_screenshot_name") val coverScreenshotName: String = "",
    @SerialName("subtitle_settings") val subtitleSettings: SubtitleSettingsDto = SubtitleSettingsDto(),
    @SerialName("jav_id") val javId: Long? = null,
    val jav: JavDto? = null,
    val tags: List<TagDto> = emptyList(),
    val locations: List<VideoLocationDto> = emptyList(),
) {
    /** /videos 按位置分页返回，同一 video_id 可能有多个位置副本 */
    val uniqueKey: String
        get() = if (locationId > 0) "loc_$locationId" else "vid_$id"

    /** 展示用标题：优先 JAV 番号 + 标题，否则文件名 */
    fun displayTitle(preferZhTitle: Boolean = true): String =
        jav?.let { "${it.code} ${it.displayTitle(preferZhTitle)}".trim() } ?: filename

    val displayTitle: String get() = displayTitle(preferZhTitle = true)
}

@Serializable
data class VideoDirectoryDto(
    @SerialName("directory_id") val directoryId: Long = 0,
    val path: String = "",
    val videos: List<String> = emptyList(),
    @SerialName("video_count") val videoCount: Int = 0,
)

@Serializable
data class VideoDirectoryListResponse(
    @SerialName("directory_paths") val directoryPaths: Map<String, String> = emptyMap(),
    val items: List<VideoDirectoryDto> = emptyList(),
)

@Serializable
data class JavSampleImageDto(
    @SerialName("thumbnail_url") val thumbnailUrl: String = "",
    @SerialName("detail_url") val detailUrl: String = "",
) {
    val isNotFoundSentinel: Boolean
        get() = thumbnailUrl == NOT_FOUND_SENTINEL && detailUrl == NOT_FOUND_SENTINEL

    companion object {
        const val NOT_FOUND_SENTINEL = ":not_found"
    }
}

@Serializable
data class SampleImagesResolveResponse(
    @SerialName("sample_images") val sampleImages: List<JavSampleImageDto> = emptyList(),
)

@Serializable
data class UpdateJavItemRequest(
    @SerialName("favorite_rating") val favoriteRating: Double? = null,
)

@Serializable
data class JavDto(
    val id: Long = 0,
    val code: String = "",
    val title: String = "",
    @SerialName("zh_title") val zhTitle: String = "",
    @SerialName("release_unix") val releaseUnix: Long = 0,
    @SerialName("duration_min") val durationMin: Int = 0,
    /** 上游为三态指针 *bool：true=无码，false=有码，null=未知 */
    @SerialName("is_uncensored") val isUncensored: Boolean? = null,
    @SerialName("favorite_rating") val favoriteRating: Double = 0.0,
    @SerialName("watched_ms") val watchedMs: Long = 0,
    @SerialName("cover_crop_position") val coverCropPosition: Double = 1.0,
    @SerialName("sample_images") val sampleImages: List<JavSampleImageDto> = emptyList(),
    @SerialName("favorite_count") val favoriteCount: Int = 0,
    @SerialName("series_id") val seriesId: Long? = null,
    val series: SeriesDto? = null,
    val studio: StudioDto? = null,
    val tags: List<TagDto> = emptyList(),
    val idols: List<IdolDto> = emptyList(),
    val videos: List<VideoDto> = emptyList(),
) {
    fun displayTitle(preferZh: Boolean = true): String =
        if (preferZh && zhTitle.isNotBlank()) zhTitle else title

    val sampleImagesNotFound: Boolean
        get() = sampleImages.size == 1 && sampleImages[0].isNotFoundSentinel

    val validSampleImages: List<JavSampleImageDto>
        get() = if (sampleImagesNotFound) emptyList() else sampleImages
}

/** /jav/prefixes 返回项：番号前缀及其归属片商、作品数 */
@Serializable
data class PrefixDto(
    val prefix: String = "",
    @SerialName("studio_id") val studioId: Long? = null,
    @SerialName("studio_name") val studioName: String = "",
    @SerialName("is_uncensored") val isUncensored: Boolean? = null,
    @SerialName("work_count") val workCount: Int = 0,
    @SerialName("sample_code") val sampleCode: String = "",
)

@Serializable
data class JavListResponse(
    val items: List<JavDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class JavFilterOptionsResponse(
    val total: Int = 0,
    @SerialName("solo_count") val soloCount: Int = 0,
    val prefixes: List<PrefixDto> = emptyList(),
    val idols: List<IdolDto> = emptyList(),
    val tags: List<TagDto> = emptyList(),
    val studios: List<StudioDto> = emptyList(),
    val series: List<SeriesDto> = emptyList(),
)

@Serializable
data class StudioCodePrefixDto(
    val prefix: String = "",
    @SerialName("work_count") val workCount: Int = 0,
)

@Serializable
data class StudioDto(
    val id: Long = 0,
    val name: String = "",
    val aliases: List<String> = emptyList(),
    @SerialName("work_count") val workCount: Int = 0,
    @SerialName("sample_code") val sampleCode: String = "",
    @SerialName("favorite_count") val favoriteCount: Int = 0,
    @SerialName("code_prefixes") val codePrefixes: List<StudioCodePrefixDto> = emptyList(),
    val series: List<SeriesDto> = emptyList(),
)

@Serializable
data class IdolDto(
    val id: Long = 0,
    val name: String = "",
    val aliases: List<String> = emptyList(),
    @SerialName("roman_name") val romanName: String = "",
    @SerialName("japanese_name") val japaneseName: String = "",
    @SerialName("chinese_name") val chineseName: String = "",
    @SerialName("cover_code") val coverCode: String = "",
    @SerialName("cover_crop_left") val coverCropLeft: Double = 0.53,
    @SerialName("work_count") val workCount: Int = 0,
    @SerialName("favorite_count") val favoriteCount: Int = 0,
    @SerialName("height_cm") val heightCm: Int? = null,
    @SerialName("birth_date") val birthDate: String? = null,
    val bust: Int? = null,
    val waist: Int? = null,
    val hips: Int? = null,
    val cup: Int? = null,
) {
    fun displayName(preferChinese: Boolean = true): String =
        if (preferChinese) chineseName.ifBlank { japaneseName.ifBlank { name } }
        else japaneseName.ifBlank { name.ifBlank { chineseName } }

    val displayName: String get() = displayName(preferChinese = true)
}

@Serializable
data class IdolListResponse(
    val items: List<IdolDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class StudioListResponse(
    val items: List<StudioDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class SeriesDto(
    val id: Long = 0,
    val name: String = "",
    @SerialName("zh_name") val zhName: String = "",
    @SerialName("studio_id") val studioId: Long? = null,
    @SerialName("studio_name") val studioName: String = "",
    @SerialName("work_count") val workCount: Int = 0,
    @SerialName("sample_code") val sampleCode: String = "",
    @SerialName("favorite_count") val favoriteCount: Int = 0,
) {
    fun displayName(preferZh: Boolean = true): String =
        if (preferZh && zhName.isNotBlank()) zhName else name
}

@Serializable
data class SeriesListResponse(
    val items: List<SeriesDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class TagCategoryDto(
    val id: Long = 0,
    val name: String = "",
    @SerialName("sort_order") val sortOrder: Int = 0,
)

@Serializable
data class TagDto(
    val id: Long = 0,
    val name: String = "",
    @SerialName("simplified_name") val simplifiedName: String = "",
    @SerialName("category_id") val categoryId: Long? = null,
    val category: String = "",
    val provider: Int = 0,
    val count: Int = 0,
) {
    fun displayName(preferSimplified: Boolean = true): String =
        if (preferSimplified && simplifiedName.isNotBlank()) simplifiedName else name
}

@Serializable
data class StreamsResponse(
    @SerialName("video_id") val videoId: Long = 0,
    @SerialName("location_id") val locationId: Long = 0,
    @SerialName("preferred_kind") val preferredKind: String = "direct",
    val sources: List<StreamSourceDto> = emptyList(),
    @SerialName("video_codec") val videoCodec: String = "",
    @SerialName("audio_codec") val audioCodec: String = "",
)

@Serializable
data class StreamSourceDto(
    val kind: String = "",
    val src: String = "",
    @SerialName("mime_type") val mimeType: String = "",
    val label: String = "",
)

@Serializable
data class ScreenshotDto(
    val name: String = "",
    val url: String = "",
    @SerialName("is_cover") val isCover: Boolean = false,
)

@Serializable
data class ScreenshotListResponse(
    val items: List<ScreenshotDto> = emptyList(),
)

// ---- 收藏夹 ----

@Serializable
data class FavoriteGroupDto(
    val id: Long = 0,
    @SerialName("entity_type") val entityType: String = "",
    val name: String = "",
    @SerialName("sort_order") val sortOrder: Int = 0,
    val count: Int = 0,
)

@Serializable
data class FavoriteGroupListResponse(
    val items: List<FavoriteGroupDto> = emptyList(),
)

@Serializable
data class CreateFavoriteGroupRequest(
    val name: String,
)

@Serializable
data class FavoriteSelectionResponse(
    @SerialName("selected_group_ids") val selectedGroupIds: List<Long> = emptyList(),
)

@Serializable
data class FavoriteSelectionRequest(
    @SerialName("group_ids") val groupIds: List<Long>,
)
