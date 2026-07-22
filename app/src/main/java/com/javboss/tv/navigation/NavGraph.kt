package com.javboss.tv.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.javboss.tv.ui.detail.DetailScreen
import com.javboss.tv.ui.home.HomeScreen
import com.javboss.tv.ui.login.LoginScreen
import com.javboss.tv.ui.player.PlayerScreen

object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
    const val DETAIL = "detail/{videoId}?code={code}"
    const val PLAYER = "player/{videoId}"

    fun detail(videoId: Long, code: String? = null) =
        "detail/$videoId" + (code?.takeIf { it.isNotBlank() }
            ?.let { "?code=${android.net.Uri.encode(it)}" } ?: "")
    fun player(videoId: Long) = "player/$videoId"
}

@Composable
fun JavBossNavGraph(startWithSession: Boolean) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = if (startWithSession) Routes.HOME else Routes.LOGIN,
    ) {
        composable(Routes.LOGIN) {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.HOME) {
            HomeScreen(
                onVideoClick = { videoId, code -> navController.navigate(Routes.detail(videoId, code)) },
                onSessionExpired = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(0) { inclusive = true }
                    }
                },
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
            ),
        ) { entry ->
            val videoId = entry.arguments?.getLong("videoId") ?: return@composable
            DetailScreen(
                videoId = videoId,
                javCode = entry.arguments?.getString("code"),
                onPlay = { navController.navigate(Routes.player(videoId)) },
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
            arguments = listOf(navArgument("videoId") { type = NavType.LongType }),
        ) { entry ->
            val videoId = entry.arguments?.getLong("videoId") ?: return@composable
            PlayerScreen(
                videoId = videoId,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
