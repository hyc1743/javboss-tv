package com.javboss.tv.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.javboss.tv.JavBossApp
import com.javboss.tv.ui.detail.DetailScreen
import com.javboss.tv.ui.home.HomeScreen
import com.javboss.tv.ui.login.LoginScreen
import com.javboss.tv.ui.player.PlayerScreen
import kotlinx.coroutines.launch

object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
    const val DETAIL = "detail/{videoId}?code={code}&javId={javId}&locationId={locationId}"
    const val PLAYER = "player/{videoId}?locationId={locationId}"

    fun detail(videoId: Long, code: String? = null, javId: Long = 0L, locationId: Long = 0L): String {
        val params = buildList {
            code?.takeIf { it.isNotBlank() }?.let { add("code=${android.net.Uri.encode(it)}") }
            if (javId > 0L) add("javId=$javId")
            if (locationId > 0L) add("locationId=$locationId")
        }
        return if (params.isEmpty()) "detail/$videoId" else "detail/$videoId?${params.joinToString("&")}"
    }

    fun player(videoId: Long, locationId: Long = 0L): String =
        if (locationId > 0L) "player/$videoId?locationId=$locationId" else "player/$videoId"
}

@Composable
fun JavBossNavGraph(startWithSession: Boolean) {
    val navController = rememberNavController()

    val goLogin = {
        navController.navigate(Routes.LOGIN) {
            popUpTo(0) { inclusive = true }
        }
    }

    // 主动登出：本地先行（立即清会话回登录页，不被网络阻塞）；
    // 服务端登出后台异步通知，需在清 Cookie 前发起才能带上会话
    val app = LocalContext.current.applicationContext as JavBossApp
    val scope = rememberCoroutineScope()
    val doLogout: () -> Unit = {
        scope.launch {
            launch { app.container.authRepository.notifyServerLogout() }
            app.container.authRepository.clearLocalSession()
            goLogin()
        }
    }

    NavHost(
        navController = navController,
        startDestination = if (startWithSession) Routes.HOME else Routes.LOGIN,
    ) {
        composable(Routes.LOGIN) {
            LoginScreen(
                onLoginSuccess = {
                    scope.launch { app.container.refreshServerConfig() }
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.HOME) {
            LaunchedEffect(Unit) { app.container.refreshServerConfig() }
            HomeScreen(
                onVideoClick = { videoId, code, javId, locationId ->
                    navController.navigate(Routes.detail(videoId, code, javId, locationId))
                },
                onSessionExpired = goLogin,
                onLogout = doLogout,
            )
        }
        composable(
            route = Routes.DETAIL,
            arguments = listOf(
                navArgument("videoId") { type = NavType.LongType },
                navArgument("code") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("javId") {
                    type = NavType.LongType
                    defaultValue = 0L
                },
                navArgument("locationId") {
                    type = NavType.LongType
                    defaultValue = 0L
                },
            ),
        ) { entry ->
            val videoId = entry.arguments?.getLong("videoId") ?: return@composable
            val javId = entry.arguments?.getLong("javId") ?: 0L
            val locationId = entry.arguments?.getLong("locationId") ?: 0L
            DetailScreen(
                videoId = videoId,
                javCode = entry.arguments?.getString("code"),
                javId = javId,
                locationId = locationId,
                onPlay = { playVideoId, playLocationId ->
                    navController.navigate(Routes.player(playVideoId, playLocationId))
                },
                onBack = { navController.popBackStack() },
                onSessionExpired = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
        composable(
            route = Routes.PLAYER,
            arguments = listOf(
                navArgument("videoId") { type = NavType.LongType },
                navArgument("locationId") {
                    type = NavType.LongType
                    defaultValue = 0L
                },
            ),
        ) { entry ->
            val videoId = entry.arguments?.getLong("videoId") ?: return@composable
            val locationId = entry.arguments?.getLong("locationId") ?: 0L
            PlayerScreen(
                videoId = videoId,
                locationId = locationId,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
