package com.javboss.tv

import android.app.ActivityManager
import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Precision
import com.javboss.tv.data.AuthRepository
import com.javboss.tv.data.SessionManager
import com.javboss.tv.data.SettingsManager
import com.javboss.tv.data.VideoRepository
import com.javboss.tv.data.api.ApiClient
import com.javboss.tv.data.api.SessionCookieJar
import com.javboss.tv.data.api.dto.ServerConfig
import com.javboss.tv.data.localproxy.AuthProxy
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath

/**
 * 详情页 → 作品库的筛选请求（点标签/演员/片商/系列回筛）。
 * 详情页写入，作品库读取并应用后清空。
 */
data class JavFilterRequest(
    val idolId: Long? = null,
    val idolName: String = "",
    val studioId: Long? = null,
    val studioName: String = "",
    val seriesId: Long? = null,
    val seriesName: String = "",
    val tagId: Long? = null,
)

/**
 * 手动 DI 容器：学习项目先不用 Hilt，看清依赖组装过程更有价值。
 */
class AppContainer(context: Application) {
    val session = SessionManager(context)
    val settings = SettingsManager(context)
    val cookieJar = SessionCookieJar(session)
    val apiClient = ApiClient(session, cookieJar)
    val authRepository = AuthRepository(session, apiClient)
    val videoRepository = VideoRepository(apiClient)
    val authProxy = AuthProxy(apiClient.okHttpClient, apiClient::absoluteUrl, apiClient::isServerUrl)

    /** 详情页发起的"回作品库筛选"请求 */
    val pendingJavFilter = mutableStateOf<JavFilterRequest?>(null)

    /** 服务端全局配置缓存（翻译开关、标签简繁、演员中文名偏好等） */
    val serverConfig = mutableStateOf(ServerConfig())

    suspend fun refreshServerConfig() {
        videoRepository.getServerConfig()?.let { serverConfig.value = it }
    }
}

class JavBossApp : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // 恢复上次会话（服务器地址 + Cookie），字节级数据，阻塞读可接受
        runBlocking {
            container.session.restore()
            container.settings.restore()
            container.cookieJar.restoreFromSession()
        }
    }

    /**
     * Coil 复用同一个 OkHttpClient，封面图请求自动带上登录 Cookie。
     * 针对极米 Z6X 等 1.5–2GB 内存 / 8–16GB 存储投影仪优化：
     * - RGB_565 解码（不透明封面图内存减半）+ INEXACT 按需降采样
     * - 内存缓存控制在 15%（低内存设备）~ 20%，磁盘缓存封顶 48MB
     * - 关闭 crossfade 减少中低端 SoC 滚动掉帧
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val am = getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val isLowRam = am?.isLowRamDevice == true || memInfo.totalMem in 1L..(2_600_000_000L)
        val memCachePercent = if (isLowRam) 0.14 else 0.20

        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { container.apiClient.okHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, memCachePercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_cache").toOkioPath())
                    .maxSizeBytes(48L * 1024L * 1024L)
                    .build()
            }
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowHardware(true)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }
}
