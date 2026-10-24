package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.HomeTabItem
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.RegisterTabRefresh
import dev.frost819.newbv.app.ui.component.TopNav
import dev.frost819.newbv.app.viewmodel.home.HomeViewModel
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.launch
import androidx.compose.material3.Scaffold as Material3Scaffold

/**
 * 首页内容（TopNav + 3 个子 Tab）。
 *
 * 顶部 Tab 按首选项排序，Tab 切换使用 [AnimatedContent] 横向滑动。
 * 双击当前 Tab 或菜单键请求同一挂起刷新事务，由宿主显示完成结果。
 *
 * @param navFocusRequester 顶部 Tab 的焦点请求器（由 MainScreen 传入）。
 * @param navController 导航控制器（跳转详情页等）。
 * @param focusSaver 焦点恢复器（由 MainScreen 共享传入）。
 * @param selectedHomeTab 全局导航选择的首页内容流，为 null 时使用本地 Tab。
 * @param showTopNavigation 是否显示本地子导航。
 * @param onRefreshFocus 全局导航模式下刷新后的焦点入口。
 */
@Composable
fun HomeContent(
    navFocusRequester: FocusRequester,
    navController: NavController,
    focusSaver: FocusSaver,
    viewModel: HomeViewModel = hiltViewModel(),
    selectedHomeTab: HomeTopNavItem? = null,
    showTopNavigation: Boolean = true,
    onRefreshFocus: (() -> Unit)? = null,
) {
    val tabStateHolder = rememberSaveableStateHolder()
    val firstTab = remember { Prefs.firstHomeTopNavItem }
    var selectedTab by rememberSaveable { mutableStateOf(firstTab) }
    var focusOnContent by remember { mutableStateOf(false) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val activeTab = selectedHomeTab ?: selectedTab
    val refreshRegistry = LocalTabRefreshRegistry.current
    val refreshScope = rememberCoroutineScope()
    RegisterTabRefresh(owner = LeftNaviItem.Home, contentKey = activeTab) {
        viewModel.refreshForUser(activeTab)
    }
    val refreshTab: (HomeTopNavItem) -> Unit = { tab ->
        if (refreshRegistry != null) {
            refreshRegistry.request(LeftNaviItem.Home, contentKey = tab)
        } else {
            refreshScope.launch { viewModel.refreshForUser(tab) }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == HomeTopNavItem.Dynamics && uiState.dynamicItems.isEmpty()) {
            viewModel.loadDynamic()
        }
    }

    val reorderedItems =
        remember {
            val allItems = HomeTopNavItem.entries
            val startIndex = allItems.indexOf(firstTab)
            if (startIndex == -1) {
                allItems.map { HomeTabItem(it) }
            } else {
                (allItems.drop(startIndex) + allItems.take(startIndex)).map { HomeTabItem(it) }
            }
        }

    Material3Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            if (showTopNavigation) {
                TopNav(
                    modifier = Modifier.focusRequester(navFocusRequester),
                    items = reorderedItems,
                    selectedIndex = reorderedItems.indexOf(HomeTabItem(selectedTab)),
                    isLargePadding = !focusOnContent,
                    onSelectedChanged = { nav ->
                        val tab = (nav as HomeTabItem).item
                        selectedTab = tab
                        if (tab == HomeTopNavItem.Dynamics && uiState.dynamicItems.isEmpty()) {
                            viewModel.loadDynamic()
                        }
                    },
                    onDoubleClick = { nav -> refreshTab((nav as HomeTabItem).item) },
                    refreshingItem =
                        HomeTabItem(activeTab).takeIf {
                            refreshRegistry?.isRefreshing(LeftNaviItem.Home, activeTab) == true
                        },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .padding(innerPadding)
                    .then(if (showTopNavigation) Modifier else Modifier.focusRequester(navFocusRequester))
                    .onFocusChanged { focusOnContent = it.hasFocus }
                    .onPreviewKeyEvent { event ->
                        if (event.key == Key.Menu && event.type == KeyEventType.KeyUp) {
                            refreshTab(activeTab)
                            if (onRefreshFocus != null) onRefreshFocus() else navFocusRequester.requestFocus()
                            return@onPreviewKeyEvent true
                        }
                        false
                    },
        ) {
            if (!showTopNavigation) {
                tabStateHolder.SaveableStateProvider(activeTab) {
                    HomeFeedContent(
                        screen = activeTab,
                        viewModel = viewModel,
                        navController = navController,
                        focusSaver = focusSaver,
                        onFocusNavigation = {
                            if (onRefreshFocus != null) {
                                onRefreshFocus()
                                true
                            } else {
                                navFocusRequester.requestFocus()
                            }
                        },
                    )
                }
            } else {
                AnimatedContent(
                    targetState = activeTab,
                    label = "home-animated-content",
                    transitionSpec = {
                        val coefficient = 10
                        if (reorderedItems.indexOf(HomeTabItem(targetState)) <
                            reorderedItems.indexOf(HomeTabItem(initialState))
                        ) {
                            fadeIn() + slideInHorizontally { -it / coefficient } togetherWith
                                fadeOut() + slideOutHorizontally { it / coefficient }
                        } else {
                            fadeIn() + slideInHorizontally { it / coefficient } togetherWith
                                fadeOut() + slideOutHorizontally { -it / coefficient }
                        }
                    },
                ) { screen ->
                    HomeFeedContent(
                        screen = screen,
                        viewModel = viewModel,
                        navController = navController,
                        focusSaver = focusSaver,
                        onFocusNavigation = { navFocusRequester.requestFocus() },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeFeedContent(
    screen: HomeTopNavItem,
    viewModel: HomeViewModel,
    navController: NavController,
    focusSaver: FocusSaver,
    onFocusNavigation: () -> Boolean,
) {
    when (screen) {
        HomeTopNavItem.Recommend ->
            RecommendScreen(
                viewModel = viewModel,
                navController = navController,
                focusSaver = focusSaver,
            )
        HomeTopNavItem.Popular ->
            PopularScreen(
                viewModel = viewModel,
                navController = navController,
                focusSaver = focusSaver,
                onFocusNavigation = onFocusNavigation,
            )
        HomeTopNavItem.Dynamics ->
            DynamicsScreen(
                viewModel = viewModel,
                navController = navController,
                focusSaver = focusSaver,
            )
    }
}
