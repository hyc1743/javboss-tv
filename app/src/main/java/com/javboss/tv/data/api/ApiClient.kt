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
import com.javboss.tv.data.api.dto.JavListResponse
import com.javboss.tv.data.api.dto.LoginRequest
import com.javboss.tv.data.api.dto.LoginResponse
import com.javboss.tv.data.api.dto.PrefixDto
import com.javboss.tv.data.api.dto.ScreenshotListResponse
import com.javboss.tv.data.api.dto.SeriesDto
import com.javboss.tv.data.api.dto.SeriesListResponse
import com.javboss.tv.data.api.dto.StreamsResponse
import com.javboss.tv.data.api.dto.StudioListResponse
import com.javboss.tv.data.api.dto.TagDto
import com.javboss.tv.data.api.dto.VideoDto
import com.javboss.tv.data.api.dto.VideoListResponse
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/** 与服务端 Gin 路由一一对应（见 JavBoss/internal/server/api.go） */
interface JavBossApi {

    @GET("auth/status")
    suspend fun authStatus(): AuthStatusResponse

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    @POST("auth/logout")
    suspend fun logout()

    @GET("videos")
    suspend fun listVideos(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("search") search: String = "",
        @Query("sort") sort: String = "",
    ): VideoListResponse

    @GET("videos/{id}")
    suspend fun getVideo(@Path("id") id: Long): VideoDto

    @GET("videos/{id}/streams")
    suspend fun getStreams(@Path("id") id: Long): StreamsResponse

    @POST("videos/{id}/play")
    suspend fun incrementPlayCount(@Path("id") id: Long)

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
        @Query("solo") solo: Int = 0,
        @Query("sort") sort: String = "",
        @Query("seed") seed: Long? = null,
        @Query("favorite_group_id") favoriteGroupId: Long? = null,
    ): JavListResponse

    @GET("jav/prefixes")
    suspend fun listJavPrefixes(): List<PrefixDto>

    @GET("jav/idols")
    suspend fun listJavIdols(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("search") search: String = "",
        @Query("sort") sort: String = "",
    ): IdolListResponse

    @GET("jav/studios")
    suspend fun listJavStudios(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("search") search: String = "",
    ): StudioListResponse

    @GET("jav/series")
    suspend fun listJavSeries(
        @Query("limit") limit: Int = 25,
        @Query("offset") offset: Int = 0,
        @Query("search") search: String = "",
    ): SeriesListResponse

    @GET("jav/series/{id}")
    suspend fun getJavSeries(@Path("id") id: Long): SeriesDto

    @GET("videos/{id}/screenshots")
    suspend fun listVideoScreenshots(@Path("id") id: Long): ScreenshotListResponse

    // ---- 收藏夹（作品维度，entity=jav） ----

    @GET("jav/jav-favorite-groups")
    suspend fun listJavFavoriteGroups(): FavoriteGroupListResponse

    @POST("jav/jav-favorite-groups")
    suspend fun createJavFavoriteGroup(@Body body: CreateFavoriteGroupRequest): FavoriteGroupDto

    @GET("jav/items/{id}/favorite-groups")
    suspend fun getJavFavoriteSelection(@Path("id") id: Long): FavoriteSelectionResponse

    @PUT("jav/items/{id}/favorite-groups")
    suspend fun replaceJavFavoriteGroups(@Path("id") id: Long, @Body body: FavoriteSelectionRequest)

    @GET("jav/tags")
    suspend fun listJavTags(): List<TagDto>
}

/** 登录态失效（服务端返回 401）时抛出，UI 层捕获后跳回登录页 */
class AuthExpiredException : Exception("登录状态已失效")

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

    @Volatile
    private var cachedApi: Pair<String, JavBossApi>? = null

    fun api(): JavBossApi {
        val baseUrl = session.serverUrl.trimEnd('/') + "/"
        cachedApi?.let { if (it.first == baseUrl) return it.second }
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        val api = retrofit.create(JavBossApi::class.java)
        cachedApi = baseUrl to api
        return api
    }

    /** 图片绝对地址：服务端返回的 src 多为相对路径，统一在这里拼 base */
    fun isServerUrl(url: String): Boolean = ServerOrigin.matches(session.serverUrl, url)

    fun absoluteUrl(pathOrUrl: String): String {
        val url = if (pathOrUrl.contains("://")) pathOrUrl
        else session.serverUrl.trimEnd('/') + "/" + pathOrUrl.trimStart('/')
        require(isServerUrl(url)) { "资源地址必须与当前服务器同源" }
        return url
    }

    fun videoThumbnailUrl(videoId: Long) = absoluteUrl("videos/$videoId/thumbnail")
    fun javCoverUrl(code: String) = absoluteUrl("jav/$code/cover")
    fun videoScreenshotUrl(videoId: Long, name: String) =
        absoluteUrl("videos/$videoId/screenshots/${android.net.Uri.encode(name)}")

    /** 把错误响应体解析成可读信息 */
    fun parseError(body: String?): String =
        body?.let {
            runCatching { json.decodeFromString<ApiErrorResponse>(it).displayMessage }.getOrNull()
        } ?: "请求失败"
}
