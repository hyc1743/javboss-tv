package com.javboss.tv.data

import com.javboss.tv.data.api.ApiClient
import com.javboss.tv.data.api.dto.CreateFavoriteGroupRequest
import com.javboss.tv.data.api.dto.FavoriteGroupDto
import com.javboss.tv.data.api.dto.FavoriteSelectionRequest
import com.javboss.tv.data.api.dto.IdolListResponse
import com.javboss.tv.data.api.dto.JavListResponse
import com.javboss.tv.data.api.dto.PrefixDto
import com.javboss.tv.data.api.dto.SeriesDto
import com.javboss.tv.data.api.dto.SeriesListResponse
import com.javboss.tv.data.api.dto.StreamsResponse
import com.javboss.tv.data.api.dto.StudioListResponse
import com.javboss.tv.data.api.dto.TagDto
import com.javboss.tv.data.api.dto.VideoDto
import com.javboss.tv.data.api.dto.VideoListResponse

class VideoRepository(private val apiClient: ApiClient) {

    suspend fun listVideos(limit: Int, offset: Int, search: String = ""): VideoListResponse =
        apiClient.api().listVideos(limit = limit, offset = offset, search = search)

    suspend fun getVideo(id: Long): VideoDto =
        apiClient.api().getVideo(id)

    suspend fun getStreams(id: Long): StreamsResponse =
        apiClient.api().getStreams(id)

    /** 播放源地址转绝对 URL，按服务端 preferred 排序（direct 优先时直排在最前） */
    suspend fun resolvePlayUrls(id: Long): List<String> {
        val streams = getStreams(id)
        val sorted = streams.sources.sortedByDescending { it.kind == streams.preferredKind }
        return sorted.map { apiClient.absoluteUrl(it.src) }
    }

    suspend fun reportPlay(id: Long) {
        runCatching { apiClient.api().incrementPlayCount(id) }
    }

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
            solo = if (solo) 1 else 0,
            sort = sort,
            seed = seed,
            favoriteGroupId = favoriteGroupId,
        )

    suspend fun listJavPrefixes(): List<PrefixDto> =
        apiClient.api().listJavPrefixes()

    suspend fun listJavTags(): List<TagDto> =
        apiClient.api().listJavTags()

    suspend fun listJavIdols(limit: Int, offset: Int, search: String = "", sort: String = ""): IdolListResponse =
        apiClient.api().listJavIdols(limit = limit, offset = offset, search = search, sort = sort)

    suspend fun listJavStudios(limit: Int, offset: Int, search: String = ""): StudioListResponse =
        apiClient.api().listJavStudios(limit = limit, offset = offset, search = search)

    suspend fun listJavSeries(limit: Int, offset: Int, search: String = ""): SeriesListResponse =
        apiClient.api().listJavSeries(limit = limit, offset = offset, search = search)

    suspend fun getJavSeries(id: Long): SeriesDto? =
        runCatching { apiClient.api().getJavSeries(id) }.getOrNull()

    suspend fun listVideoScreenshots(videoId: Long) =
        runCatching { apiClient.api().listVideoScreenshots(videoId).items }.getOrDefault(emptyList())

    // ---- 收藏夹 ----

    suspend fun listJavFavoriteGroups() =
        apiClient.api().listJavFavoriteGroups().items

    suspend fun createJavFavoriteGroup(name: String) =
        apiClient.api().createJavFavoriteGroup(CreateFavoriteGroupRequest(name))

    suspend fun getJavFavoriteSelection(javId: Long) =
        apiClient.api().getJavFavoriteSelection(javId).selectedGroupIds

    suspend fun replaceJavFavoriteGroups(javId: Long, groupIds: List<Long>) =
        apiClient.api().replaceJavFavoriteGroups(javId, FavoriteSelectionRequest(groupIds))
}
