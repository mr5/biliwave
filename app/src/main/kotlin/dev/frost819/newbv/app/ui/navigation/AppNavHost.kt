package dev.frost819.newbv.app.ui.navigation

import androidx.activity.addCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import dev.frost819.newbv.app.ui.screen.course.courseDetailScreen
import dev.frost819.newbv.app.ui.screen.detail.videoDetailScreen
import dev.frost819.newbv.app.ui.screen.home.homeScreen
import dev.frost819.newbv.app.ui.screen.live.liveAreaScreen
import dev.frost819.newbv.app.ui.screen.live.liveFollowScreen
import dev.frost819.newbv.app.ui.screen.login.loginScreen
import dev.frost819.newbv.app.ui.screen.pgc.pgcBrowseScreens
import dev.frost819.newbv.app.ui.screen.pgc.pgcFeatureScreen
import dev.frost819.newbv.app.ui.screen.player.livePlayerScreen
import dev.frost819.newbv.app.ui.screen.player.videoPlayerScreen
import dev.frost819.newbv.app.ui.screen.search.searchResultScreen
import dev.frost819.newbv.app.ui.screen.settings.settingsScreen
import dev.frost819.newbv.app.ui.screen.user.followScreen
import dev.frost819.newbv.app.ui.screen.user.userSpaceScreen
import dev.frost819.newbv.app.ui.screen.user.userSwitchScreen
import dev.frost819.newbv.core.log.Loggers
import dev.frost819.newbv.core.theme.LocalReduceMotion
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 应用 Navigation 宿主。
 *
 * 单 Activity 架构：所有页面通过 Navigation-Compose 导航，无新 Activity 启动。
 * 路由定义见 [Routes]。
 *
 * @param navController 导航控制器，默认使用 [rememberNavController]
 * @param startDestination 起始路由，默认 [HomeRoute]
 */
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    startDestination: Any = HomeRoute,
) {
    val logger = Loggers.get("AppNavHost")
    val reduceMotion = LocalReduceMotion.current

    LaunchedEffect(navController) {
        var previousRoute: String? = null
        navController.currentBackStackEntryFlow.collect { entry ->
            val route = entry.destination.route?.substringAfterLast('.') ?: "unknown"
            if (previousRoute != null && previousRoute != route) {
                logger.info { "[NAV] from=$previousRoute to=$route" }
            }
            previousRoute = route
        }
    }

    GuardBackDuringPop(navController)
    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { if (reduceMotion) EnterTransition.None else fadeIn(tween(700)) },
        exitTransition = { if (reduceMotion) ExitTransition.None else fadeOut(tween(700)) },
        popEnterTransition = { if (reduceMotion) EnterTransition.None else fadeIn(tween(700)) },
        popExitTransition = { if (reduceMotion) ExitTransition.None else fadeOut(tween(700)) },
    ) {
        // ── 主流程 ────────────────────────────────────────────────────
        homeScreen(navController)
        searchResultScreen(navController)

        // ── 视频详情 ─────────────────────────────────────────────────
        videoDetailScreen(navController)
        courseDetailScreen(navController)

        // ── 直播 ─────────────────────────────────────────────────────
        liveAreaScreen(navController)
        liveFollowScreen(navController)

        // ── 播放器 ───────────────────────────────────────────────────
        videoPlayerScreen(navController)
        livePlayerScreen(navController)

        // ── 用户 ─────────────────────────────────────────────────────
        userSpaceScreen(navController)
        followScreen(navController)

        // ── PGC ──────────────────────────────────────────────────────
        pgcFeatureScreen(navController)
        pgcBrowseScreens(navController)

        // ── 设置 ─────────────────────────────────────────────────────
        settingsScreen(navController)
        userSwitchScreen(navController)

        // ── 登录 ─────────────────────────────────────────────────────
        loginScreen(navController)
    }
}

/** 上一页的返回处理器尚未挂载时，连发的返回会落到 NavHost，甚至直接结束 Activity。 */
@Composable
internal fun GuardBackDuringPop(navController: NavHostController) {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher ?: return
    val scope = rememberCoroutineScope()
    DisposableEffect(navController, dispatcher) {
        var previous: NavBackStackEntry? = null
        var guard: Job? = null
        val listener =
            NavController.OnDestinationChangedListener { controller, _, _ ->
                val entry = controller.currentBackStackEntry ?: return@OnDestinationChangedListener
                guard?.cancel()
                if (entry === previous) {
                    // 同一帧就可能收到第二次返回，不能等到下一次重组再注册。
                    guard =
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            val callback = dispatcher.addCallback { }
                            try {
                                entry.lifecycle.currentStateFlow.first {
                                    it == Lifecycle.State.RESUMED || it == Lifecycle.State.DESTROYED
                                }
                            } finally {
                                callback.remove()
                            }
                        }
                }
                previous = controller.previousBackStackEntry
            }
        navController.addOnDestinationChangedListener(listener)
        onDispose {
            navController.removeOnDestinationChangedListener(listener)
            guard?.cancel()
        }
    }
}
