package com.javboss.tv.data

import com.javboss.tv.data.api.ApiClient
import com.javboss.tv.data.api.dto.CreateFavoriteGroupRequest
import com.javboss.tv.data.api.dto.FavoriteSelectionRequest
import com.javboss.tv.data.api.dto.IdolListResponse
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.data.api.dto.JavFilterOptionsResponse
import com.javboss.tv.data.api.dto.JavListResponse
import com.javboss.tv.data.api.dto.JavSampleImageDto
import com.javboss.tv.data.api.dto.PlaybackCheckpointRequest
import com.javboss.tv.data.api.dto.PlaybackSessionRequest
import com.javboss.tv.data.api.dto.PrefixDto
import com.javboss.tv.data.api.dto.SeriesDto
import com.javboss.tv.data.api.dto.SeriesListResponse
import com.javboss.tv.data.api.dto.ServerConfig
import com.javboss.tv.data.api.dto.StreamsResponse
import com.javboss.tv.data.api.dto.StudioListResponse
import com.javboss.tv.data.api.dto.SubtitleResolveRequest
import com.javboss.tv.data.api.dto.SubtitleSettingsDto
import com.javboss.tv.data.api.dto.SubtitleSettingsPatchRequest
import com.javboss.tv.data.api.dto.TagCategoryDto
import com.javboss.tv.data.api.dto.TagDto
import com.javboss.tv.data.api.dto.UpdateJavItemRequest
import com.javboss.tv.data.api.dto.VideoDirectoryListResponse
import com.javboss.tv.data.api.dto.VideoDto
import com.javboss.tv.data.api.dto.VideoListResponse
import java.net.URLDecoder

/** 演员身材范围筛选（对应上游 /jav/idols 的 idol_*_min/max 查询参数） */
data class IdolRange(val min: Int, val max: Int)

data class IdolProfileFilter(
    val height: IdolRange? = null,
    val age: IdolRange? = null,
    val cup: IdolRange? = null,
    val bust: IdolRange? = null,
    val waist: IdolRange? = null,
    val hips: IdolRange? = null,
) {
    val activeCount: Int
        get() = listOf(height, age, cup, bust, waist, hips).count { it != null }
}

/** 单个播放源条目（支持在播放设置中手动切换直连 Direct / HLS 转码） */
data class PlaybackSourceItem(
    val kind: String,
    val label: String,
    val url: String,
) {
    val isHls: Boolean get() = kind.equals("hls", ignoreCase = true)

    fun urlWithResolution(resolution: HlsResolution): String {
        if (!isHls || resolution == HlsResolution.ORIGINAL) return url
        val separator = if (url.contains("?")) "&" else "?"
        return "${url}${separator}resolution=${resolution.queryValue}"
    }
}

/** 播放源解析结果（附带编解码器与 location_id，便于播放设置展示与手动切源） */
data class ResolvedPlayback(
    val sources: List<PlaybackSourceItem>,
    val locationId: Long,
    val videoCodec: String,
    val audioCodec: String,
)

/** 播放时长上报结果 */
enum class WatchReportResult {
    ACCEPTED,
    EXPIRED,
    UNSUPPORTED,
    FAILED,
}

/** 服务端字幕解析结果（POST /videos/{id}/subtitles/resolve） */
data class ResolvedSubtitle(
    val status: String,
    val format: String,
    val content: ByteArray? = null,
    val key: String = "",
    val language: String = "",
    val source: String = "",
    val filename: String = "",
    val offsetMs: Long = 0,
    val savedTrack: String = "",
    val downloaded: Boolean = false,
)

class VideoRepository(private val apiClient: ApiClient) {

    suspend fun getServerConfig(): ServerConfig? =
        runCatching { ServerConfig.fromMap(apiClient.api().getConfig()) }.getOrNull()

    // ---- 视频 ----

    suspend fun listVideos(
        limit: Int,
        offset: Int,
        tags: List<String> = emptyList(),
        search: String = "",
        sort: String = "",
        seed: Long? = null,
        hideJav: Boolean? = null,
        directoryId: Long? = null,
        subdirectory: String? = null,
    ): VideoListResponse =
        apiClient.api().listVideos(
            limit = limit,
            offset = offset,
            tags = tags.takeIf { it.isNotEmpty() }?.joinToString(","),
            search = search,
            sort = sort,
            seed = seed,
            hideJav = hideJav?.let { if (it) 1 else 0 },
            directoryId = directoryId,
            subdirectory = subdirectory?.takeIf { it.isNotBlank() && it != "." },
        )

    suspend fun listVideoDirectories(): VideoDirectoryListResponse =
        apiClient.api().listVideoDirectories()

    suspend fun listVideoTags(hideJav: Boolean = false): List<TagDto> =
        apiClient.api().listVideoTags(hideJav = if (hideJav) 1 else 0)

    suspend fun listVideoTagCategories(): List<TagCategoryDto> =
        runCatching { apiClient.api().listVideoTagCategories() }.getOrDefault(emptyList())

    suspend fun getVideo(id: Long): VideoDto =
        apiClient.api().getVideo(id)

    suspend fun getStreams(id: Long, locationId: Long = 0): StreamsResponse =
        apiClient.api().getStreams(id = id, locationId = locationId.takeIf { it > 0 })

    /** 播放源地址转绝对 URL，按服务端 preferred 排序（direct 优先时直排在最前） */
    suspend fun resolvePlayback(id: Long, locationId: Long = 0): ResolvedPlayback {
        val streams = getStreams(id, locationId)
        val sorted = streams.sources.sortedByDescending { it.kind == streams.preferredKind }
        return ResolvedPlayback(
            sources = sorted.map {
                val displayLabel = when (it.kind.lowercase()) {
                    "direct" -> "直连原画"
                    "hls" -> "HLS 转码"
                    else -> it.label.ifBlank { it.kind }
                }
                PlaybackSourceItem(
                    kind = it.kind,
                    label = displayLabel,
                    url = apiClient.absoluteUrl(it.src),
                )
            },
            locationId = streams.locationId.takeIf { it > 0 } ?: locationId,
            videoCodec = streams.videoCodec,
            audioCodec = streams.audioCodec,
        )
    }

    suspend fun reportPlay(id: Long) {
        runCatching { apiClient.api().incrementPlayCount(id) }
    }

    /** 创建观看时长会话；旧版服务端返回 404 时返回 null（静默降级） */
    suspend fun createPlaybackSession(videoId: Long, locationId: Long = 0): Pair<String?, Boolean> {
        val res = runCatching {
            apiClient.api().createPlaybackSession(videoId, PlaybackSessionRequest(locationId.coerceAtLeast(0)))
        }.getOrNull() ?: return null to false
        if (res.code() == 404) return null to true // unsupported on legacy server
        if (!res.isSuccessful) return null to false
        return res.body()?.sessionId?.takeIf { it.isNotBlank() } to false
    }

    /** 上报累计观看毫秒数；410 表示会话过期，404 表示旧版服务端不支持 */
    suspend fun reportPlaybackSession(videoId: Long, sessionId: String, watchedMs: Long): WatchReportResult {
        val res = runCatching {
            apiClient.api().reportPlaybackSession(videoId, sessionId, PlaybackCheckpointRequest(watchedMs))
        }.getOrNull() ?: return WatchReportResult.FAILED
        return when {
            res.isSuccessful -> WatchReportResult.ACCEPTED
            res.code() == 410 -> WatchReportResult.EXPIRED
            res.code() == 404 -> WatchReportResult.UNSUPPORTED
            else -> WatchReportResult.FAILED
        }
    }

    // ---- 字幕 ----

    suspend fun getSubtitleSettings(videoId: Long): SubtitleSettingsDto? =
        runCatching { apiClient.api().getSubtitleSettings(videoId) }.getOrNull()

    suspend fun updateSubtitleSettings(
        videoId: Long,
        offsetMs: Long? = null,
        track: String? = null,
    ): SubtitleSettingsDto? =
        runCatching {
            apiClient.api().updateSubtitleSettings(
                videoId,
                SubtitleSettingsPatchRequest(offsetMs = offsetMs, track = track),
            )
        }.getOrNull()

    suspend fun resolveSubtitle(
        videoId: Long,
        locationId: Long = 0,
        format: String = "vtt",
        manual: Boolean = false,
        downloadOnly: Boolean = false,
        cacheOnly: Boolean = false,
    ): ResolvedSubtitle? {
        val res = apiClient.subtitleApi().resolveSubtitle(
            id = videoId,
            body = SubtitleResolveRequest(
                locationId = locationId.coerceAtLeast(0),
                format = format,
                manual = manual,
                downloadOnly = downloadOnly,
                cacheOnly = cacheOnly,
            ),
        )
        if (res.code() == 404) return null
        val headers = res.headers()
        val offsetMs = headers["X-Subtitle-Offset-Ms"]?.toLongOrNull() ?: 0L
        val savedTrack = decodeHeader(headers["X-Subtitle-Track"])
        if (res.code() == 204) {
            return ResolvedSubtitle(
                status = headers["X-Subtitle-Status"].orEmpty().ifBlank { "not_found" },
                format = format,
                offsetMs = offsetMs,
                savedTrack = savedTrack,
            )
        }
        if (!res.isSuccessful) {
            throw IllegalStateException(apiClient.parseError(res.errorBody()?.string()))
        }
        val bytes = res.body()?.bytes() ?: return null
        return ResolvedSubtitle(
            status = headers["X-Subtitle-Status"].orEmpty().ifBlank { "ready" },
            format = format,
            content = bytes,
            key = decodeHeader(headers["X-Subtitle-Key"]),
            language = headers["X-Subtitle-Language"].orEmpty(),
            source = headers["X-Subtitle-Source"].orEmpty(),
            filename = decodeHeader(headers["X-Subtitle-Filename"]),
            offsetMs = offsetMs,
            savedTrack = savedTrack,
            downloaded = headers["X-Subtitle-Downloaded"].equals("true", ignoreCase = true),
        )
    }

    private fun decodeHeader(raw: String?): String =
        raw?.takeIf { it.isNotBlank() }?.let {
            runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
        }.orEmpty()

    // ---- JAV 作品库 ----

    suspend fun searchJavs(
        limit: Int,
        offset: Int,
        search: String = "",
        idolIds: List<Long> = emptyList(),
        tagIds: List<Long> = emptyList(),
        studioId: Long? = null,
        seriesId: Long? = null,
        prefix: String = "",
        solo: Boolean = false,
        actorCounts: List<Int> = emptyList(),
        movieType: String = "",
        favoriteRatingMin: Double? = null,
        favoriteRatingMax: Double? = null,
        sort: String = "",
        seed: Long? = null,
        favoriteGroupId: Long? = null,
    ): JavListResponse =
        apiClient.api().searchJav(
            limit = limit,
            offset = offset,
            search = search,
            idolIds = idolIds.joinToString(","),
            tagIds = tagIds.joinToString(","),
            studioId = studioId,
            seriesId = seriesId,
            prefix = prefix,
            solo = if (actorCounts.isEmpty() && solo) 1 else null,
            actorCounts = actorCounts.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(","),
            movieType = movieType.takeIf { it.isNotBlank() },
            favoriteRatingMin = favoriteRatingMin,
            favoriteRatingMax = favoriteRatingMax,
            sort = sort,
            seed = seed,
            favoriteGroupId = favoriteGroupId,
        )

    suspend fun listJavFilterOptions(
        search: String = "",
        idolIds: List<Long> = emptyList(),
        tagIds: List<Long> = emptyList(),
        studioId: Long? = null,
        seriesId: Long? = null,
        prefix: String = "",
        solo: Boolean = false,
        actorCounts: List<Int> = emptyList(),
        movieType: String = "",
        favoriteRatingMin: Double? = null,
        favoriteRatingMax: Double? = null,
        favoriteGroupId: Long? = null,
    ): JavFilterOptionsResponse =
        apiClient.api().listJavFilterOptions(
            search = search,
            idolIds = idolIds.joinToString(","),
            tagIds = tagIds.joinToString(","),
            studioId = studioId,
            seriesId = seriesId,
            prefix = prefix,
            solo = if (actorCounts.isEmpty() && solo) 1 else null,
            actorCounts = actorCounts.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(","),
            movieType = movieType.takeIf { it.isNotBlank() },
            favoriteRatingMin = favoriteRatingMin,
            favoriteRatingMax = favoriteRatingMax,
            favoriteGroupId = favoriteGroupId,
        )

    suspend fun getJavItem(id: Long): JavDto? =
        runCatching { apiClient.api().getJavItem(id) }.getOrNull()

    suspend fun updateJavFavoriteRating(id: Long, rating: Double): JavDto =
        apiClient.api().updateJavItem(id, UpdateJavItemRequest(favoriteRating = rating))

    suspend fun resolveJavSampleImages(id: Long): List<JavSampleImageDto> =
        apiClient.api().resolveJavSampleImages(id).sampleImages

    suspend fun listJavPrefixes(): List<PrefixDto> =
        apiClient.api().listJavPrefixes()

    suspend fun listJavTags(): List<TagDto> =
        apiClient.api().listJavTags()

    suspend fun listJavTagCategories(): List<TagCategoryDto> =
        runCatching { apiClient.api().listJavTagCategories() }.getOrDefault(emptyList())

    suspend fun listJavIdols(
        limit: Int,
        offset: Int,
        search: String = "",
        sort: String = "",
        favoriteGroupId: Long? = null,
        profileFilter: IdolProfileFilter = IdolProfileFilter(),
    ): IdolListResponse =
        apiClient.api().listJavIdols(
            limit = limit,
            offset = offset,
            search = search,
            sort = sort,
            favoriteGroupId = favoriteGroupId,
            heightMin = profileFilter.height?.min,
            heightMax = profileFilter.height?.max,
            ageMin = profileFilter.age?.min,
            ageMax = profileFilter.age?.max,
            cupMin = profileFilter.cup?.min,
            cupMax = profileFilter.cup?.max,
            bustMin = profileFilter.bust?.min,
            bustMax = profileFilter.bust?.max,
            waistMin = profileFilter.waist?.min,
            waistMax = profileFilter.waist?.max,
            hipsMin = profileFilter.hips?.min,
            hipsMax = profileFilter.hips?.max,
        )

    suspend fun listJavStudios(
        limit: Int,
        offset: Int,
        search: String = "",
        favoriteGroupId: Long? = null,
    ): StudioListResponse =
        apiClient.api().listJavStudios(
            limit = limit,
            offset = offset,
            search = search,
            favoriteGroupId = favoriteGroupId,
        )

    suspend fun listJavSeries(
        limit: Int,
        offset: Int,
        search: String = "",
        favoriteGroupId: Long? = null,
    ): SeriesListResponse =
        apiClient.api().listJavSeries(
            limit = limit,
            offset = offset,
            search = search,
            favoriteGroupId = favoriteGroupId,
        )

    suspend fun getJavSeries(id: Long): SeriesDto? =
        runCatching { apiClient.api().getJavSeries(id) }.getOrNull()

    suspend fun listVideoScreenshots(videoId: Long) =
        runCatching { apiClient.api().listVideoScreenshots(videoId).items }.getOrDefault(emptyList())

    // ---- 收藏夹（jav / idol / studio / series） ----

    suspend fun listFavoriteGroups(entity: String = "jav") =
        apiClient.api().listFavoriteGroups(entity).items

    suspend fun listJavFavoriteGroups() = listFavoriteGroups("jav")

    suspend fun createJavFavoriteGroup(name: String) =
        apiClient.api().createFavoriteGroup("jav", CreateFavoriteGroupRequest(name))

    suspend fun getJavFavoriteSelection(javId: Long) =
        apiClient.api().getJavFavoriteSelection(javId).selectedGroupIds

    suspend fun replaceJavFavoriteGroups(javId: Long, groupIds: List<Long>) =
        apiClient.api().replaceJavFavoriteGroups(javId, FavoriteSelectionRequest(groupIds))
}
