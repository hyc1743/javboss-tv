package com.javboss.tv.data.api

import com.javboss.tv.data.SessionManager
import com.javboss.tv.data.api.dto.ApiErrorResponse
import com.javboss.tv.data.api.dto.AuthStatusResponse
import com.javboss.tv.data.api.dto.CreateFavoriteGroupRequest
import com.javboss.tv.data.api.dto.FavoriteGroupDto
import com.javboss.tv.data.api.dto.FavoriteGroupListResponse
import com.javboss.tv.data.api.dto.FavoriteSelectionRequest
import com.javboss.tv.data.api.dto.FavoriteSelectionResponse
import com.javboss.tv.data.api.dto.IdolListResponse
import com.javboss.tv.data.api.dto.JavDto
import com.javboss.tv.data.api.dto.JavFilterOptionsResponse
import com.javboss.tv.data.api.dto.JavListResponse
import com.javboss.tv.data.api.dto.LoginRequest
import com.javboss.tv.data.api.dto.LoginResponse
import com.javboss.tv.data.api.dto.PlaybackCheckpointRequest
import com.javboss.tv.data.api.dto.PlaybackSessionRequest
import com.javboss.tv.data.api.dto.PlaybackSessionResponse
import com.javboss.tv.data.api.dto.PrefixDto
import com.javboss.tv.data.api.dto.SampleImagesResolveResponse
import com.javboss.tv.data.api.dto.ScreenshotListResponse
import com.javboss.tv.data.api.dto.SeriesDto
import com.javboss.tv.data.api.dto.SeriesListResponse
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
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/** 与服务端 Gin 路由一一对应（见 JavBoss/internal/api/api.go & auth_api.go） */
interface JavBossApi {

    @GET("auth/status")
    suspend fun authStatus(): AuthStatusResponse

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @POST("auth/logout")
    suspend fun logout()

    @GET("config")
    suspend fun getConfig(): Map<String, String>

    // ---- 视频 ----

    @GET("videos")
    suspend fun listVideos(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("tags") tags: String? = null,
        @Query("search") search: String = "",
        @Query("sort") sort: String = "",
        @Query("seed") seed: Long? = null,
        @Query("hide_jav") hideJav: Int? = null,
        @Query("directory_id") directoryId: Long? = null,
        @Query("subdirectory") subdirectory: String? = null,
    ): VideoListResponse

    @GET("videos/directories")
    suspend fun listVideoDirectories(): VideoDirectoryListResponse

    @GET("tags")
    suspend fun listVideoTags(@Query("hide_jav") hideJav: Int? = null): List<TagDto>

    @GET("tags/categories")
    suspend fun listVideoTagCategories(): List<TagCategoryDto>

    @GET("videos/{id}")
    suspend fun getVideo(@Path("id") id: Long): VideoDto

    @GET("videos/{id}/streams")
    suspend fun getStreams(
        @Path("id") id: Long,
        @Query("location_id") locationId: Long? = null,
    ): StreamsResponse

    @POST("videos/{id}/play")
    suspend fun incrementPlayCount(@Path("id") id: Long)

    @POST("videos/{id}/playback-sessions")
    suspend fun createPlaybackSession(
        @Path("id") id: Long,
        @Body body: PlaybackSessionRequest,
    ): Response<PlaybackSessionResponse>

    @PUT("videos/{id}/playback-sessions/{sessionId}")
    suspend fun reportPlaybackSession(
        @Path("id") id: Long,
        @Path("sessionId") sessionId: String,
        @Body body: PlaybackCheckpointRequest,
    ): Response<Unit>

    @POST("videos/{id}/subtitles/resolve")
    suspend fun resolveSubtitle(
        @Path("id") id: Long,
        @Body body: SubtitleResolveRequest,
    ): Response<ResponseBody>

    @GET("videos/{id}/subtitle-settings")
    suspend fun getSubtitleSettings(@Path("id") id: Long): SubtitleSettingsDto

    @PATCH("videos/{id}/subtitle-settings")
    suspend fun updateSubtitleSettings(
        @Path("id") id: Long,
        @Body body: SubtitleSettingsPatchRequest,
    ): SubtitleSettingsDto

    @GET("videos/{id}/screenshots")
    suspend fun listVideoScreenshots(@Path("id") id: Long): ScreenshotListResponse

    // ---- JAV 作品库 ----

    @GET("jav")
    suspend fun searchJav(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("search") search: String = "",
        @Query("idol_ids") idolIds: String = "",
        @Query("tag_ids") tagIds: String = "",
        @Query("studio_id") studioId: Long? = null,
        @Query("series_id") seriesId: Long? = null,
        @Query("prefix") prefix: String = "",
        @Query("solo") solo: Int? = null,
        @Query("actor_counts") actorCounts: String? = null,
        @Query("movie_type") movieType: String? = null,
        @Query("favorite_rating_min") favoriteRatingMin: Double? = null,
        @Query("favorite_rating_max") favoriteRatingMax: Double? = null,
        @Query("sort") sort: String = "",
        @Query("seed") seed: Long? = null,
        @Query("favorite_group_id") favoriteGroupId: Long? = null,
    ): JavListResponse

    @GET("jav/filter-options")
    suspend fun listJavFilterOptions(
        @Query("search") search: String = "",
        @Query("idol_ids") idolIds: String = "",
        @Query("tag_ids") tagIds: String = "",
        @Query("studio_id") studioId: Long? = null,
        @Query("series_id") seriesId: Long? = null,
        @Query("prefix") prefix: String = "",
        @Query("solo") solo: Int? = null,
        @Query("actor_counts") actorCounts: String? = null,
        @Query("movie_type") movieType: String? = null,
        @Query("favorite_rating_min") favoriteRatingMin: Double? = null,
        @Query("favorite_rating_max") favoriteRatingMax: Double? = null,
        @Query("favorite_group_id") favoriteGroupId: Long? = null,
        @Query("option_limit") optionLimit: Int = 200,
    ): JavFilterOptionsResponse

    @GET("jav/items/{id}")
    suspend fun getJavItem(@Path("id") id: Long): JavDto

    @PUT("jav/items/{id}")
    suspend fun updateJavItem(
        @Path("id") id: Long,
        @Body body: UpdateJavItemRequest,
    ): JavDto

    @POST("jav/items/{id}/sample-images")
    suspend fun resolveJavSampleImages(@Path("id") id: Long): SampleImagesResolveResponse

    @GET("jav/prefixes")
    suspend fun listJavPrefixes(): List<PrefixDto>

    @GET("jav/tags")
    suspend fun listJavTags(): List<TagDto>

    @GET("jav/tag-categories")
    suspend fun listJavTagCategories(): List<TagCategoryDto>

    @GET("jav/idols")
    suspend fun listJavIdols(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("search") search: String = "",
        @Query("sort") sort: String = "",
        @Query("favorite_group_id") favoriteGroupId: Long? = null,
        @Query("idol_height_min") heightMin: Int? = null,
        @Query("idol_height_max") heightMax: Int? = null,
        @Query("idol_age_min") ageMin: Int? = null,
        @Query("idol_age_max") ageMax: Int? = null,
        @Query("idol_cup_min") cupMin: Int? = null,
        @Query("idol_cup_max") cupMax: Int? = null,
        @Query("idol_bust_min") bustMin: Int? = null,
        @Query("idol_bust_max") bustMax: Int? = null,
        @Query("idol_waist_min") waistMin: Int? = null,
        @Query("idol_waist_max") waistMax: Int? = null,
        @Query("idol_hips_min") hipsMin: Int? = null,
        @Query("idol_hips_max") hipsMax: Int? = null,
    ): IdolListResponse

    @GET("jav/studios")
    suspend fun listJavStudios(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("search") search: String = "",
        @Query("favorite_group_id") favoriteGroupId: Long? = null,
    ): StudioListResponse

    @GET("jav/series")
    suspend fun listJavSeries(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("search") search: String = "",
        @Query("favorite_group_id") favoriteGroupId: Long? = null,
    ): SeriesListResponse

    @GET("jav/series/{id}")
    suspend fun getJavSeries(@Path("id") id: Long): SeriesDto

    // ---- 收藏夹（支持 jav / idol / studio / series） ----

    @GET("jav/{entity}-favorite-groups")
    suspend fun listFavoriteGroups(@Path("entity") entity: String): FavoriteGroupListResponse

    @POST("jav/{entity}-favorite-groups")
    suspend fun createFavoriteGroup(
        @Path("entity") entity: String,
        @Body body: CreateFavoriteGroupRequest,
    ): FavoriteGroupDto

    @GET("jav/items/{id}/favorite-groups")
    suspend fun getJavFavoriteSelection(@Path("id") id: Long): FavoriteSelectionResponse

    @PUT("jav/items/{id}/favorite-groups")
    suspend fun replaceJavFavoriteGroups(@Path("id") id: Long, @Body body: FavoriteSelectionRequest)
}

/** 登录态失效（服务端返回 401）时抛出，UI 层捕获后跳回登录页；继承 IOException 避免 OkHttp 异步拦截器异常崩溃 */
class AuthExpiredException : java.io.IOException("登录状态已失效")

class ApiException(val statusCode: Int, message: String) : Exception(message)

/**
 * 网络客户端工厂。服务器地址由用户输入，运行时才能确定，
 * 所以 Retrofit 在地址变化时重建；OkHttpClient 全局复用（共享 CookieJar/连接池）。
 */
class ApiClient(
    private val session: SessionManager,
    val cookieJar: SessionCookieJar,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .addInterceptor { chain ->
            val response = chain.proceed(chain.request())
            if (response.code == 401) throw AuthExpiredException()
            response
        }
        .build()

    /** 服务端字幕查找最长可能耗时 45-55 秒，单独放宽读超时而不影响普通请求 */
    private val subtitleOkHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .readTimeout(65, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedApi: Pair<String, JavBossApi>? = null

    @Volatile
    private var cachedSubtitleApi: Pair<String, JavBossApi>? = null

    fun api(): JavBossApi {
        val baseUrl = session.serverUrl.trimEnd('/') + "/"
        cachedApi?.let { if (it.first == baseUrl) return it.second }
        val api = buildRetrofit(baseUrl, okHttpClient)
        cachedApi = baseUrl to api
        return api
    }

    fun subtitleApi(): JavBossApi {
        val baseUrl = session.serverUrl.trimEnd('/') + "/"
        cachedSubtitleApi?.let { if (it.first == baseUrl) return it.second }
        val api = buildRetrofit(baseUrl, subtitleOkHttpClient)
        cachedSubtitleApi = baseUrl to api
        return api
    }

    private fun buildRetrofit(baseUrl: String, client: OkHttpClient): JavBossApi =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(JavBossApi::class.java)

    /** 图片绝对地址：服务端返回的 src 多为相对路径，统一在这里拼 base */
    fun isServerUrl(url: String): Boolean = ServerOrigin.matches(session.serverUrl, url)

    fun absoluteUrl(pathOrUrl: String): String {
        val url = if (pathOrUrl.contains("://")) pathOrUrl
        else session.serverUrl.trimEnd('/') + "/" + pathOrUrl.trimStart('/')
        require(isServerUrl(url)) { "资源地址必须与当前服务器同源" }
        return url
    }

    fun videoThumbnailUrl(videoId: Long) = absoluteUrl("videos/$videoId/thumbnail")
    fun javCoverUrl(code: String) = absoluteUrl("jav/${android.net.Uri.encode(code)}/cover")
    fun videoScreenshotUrl(videoId: Long, name: String) =
        absoluteUrl("videos/$videoId/screenshots/${android.net.Uri.encode(name)}")

    fun javSampleImageUrl(javId: Long, index: Int, variant: String = "thumbnail") =
        absoluteUrl("jav/items/$javId/sample-images/$index/$variant")

    /** 把错误响应体解析成可读信息 */
    fun parseError(body: String?): String =
        body?.let {
            runCatching { json.decodeFromString<ApiErrorResponse>(it).displayMessage }.getOrNull()
        } ?: "请求失败"
}
