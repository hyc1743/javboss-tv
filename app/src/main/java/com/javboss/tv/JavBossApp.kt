package com.javboss.tv

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.javboss.tv.data.AuthRepository
import com.javboss.tv.data.SessionManager
import com.javboss.tv.data.SettingsManager
import com.javboss.tv.data.VideoRepository
import com.javboss.tv.data.api.ApiClient
import com.javboss.tv.data.api.SessionCookieJar
import com.javboss.tv.data.api.dto.ServerConfig
import com.javboss.tv.data.localproxy.AuthProxy
import kotlinx.coroutines.runBlocking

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

    /** Coil 复用同一个 OkHttpClient，封面图请求自动带上登录 Cookie */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { container.apiClient.okHttpClient }))
            }
            .build()
}
