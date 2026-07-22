package com.javboss.tv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.javboss.tv.data.AuthRepository
import com.javboss.tv.data.SessionManager
import com.javboss.tv.data.VideoRepository
import com.javboss.tv.data.api.ApiClient
import com.javboss.tv.data.api.SessionCookieJar
import kotlinx.coroutines.runBlocking

/**
 * 手动 DI 容器：学习项目先不用 Hilt，看清依赖组装过程更有价值。
 */
class AppContainer(context: Application) {
    val session = SessionManager(context)
    val cookieJar = SessionCookieJar(session)
    val apiClient = ApiClient(session, cookieJar)
    val authRepository = AuthRepository(session, apiClient)
    val videoRepository = VideoRepository(apiClient)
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
