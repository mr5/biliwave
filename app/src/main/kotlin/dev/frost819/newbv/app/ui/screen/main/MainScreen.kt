package dev.frost819.newbv.app.ui.screen.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.tv.material3.MaterialTheme
import dev.frost819.newbv.app.remote.RegisterAppRemoteWindow
import dev.frost819.newbv.app.ui.component.LocalRootBackToTopActive
import dev.frost819.newbv.app.ui.component.LocalRootBackToTopRegistry
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.ResumedBackHandler
import dev.frost819.newbv.app.ui.component.RootBackToTopRegistry
import dev.frost819.newbv.app.ui.component.rememberDoublePressExit
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.rememberTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.settings.HomeUpdatePrompt
import dev.frost819.newbv.app.ui.component.user.UserPanel
import dev.frost819.newbv.app.ui.navigation.PgcIndexRoute
import dev.frost819.newbv.app.ui.screen.home.HomeContent
import dev.frost819.newbv.app.ui.screen.personal.AccountBannerPart
import dev.frost819.newbv.app.ui.screen.personal.AccountBannerSlice
import dev.frost819.newbv.app.viewmodel.home.HomeViewModel
import dev.frost819.newbv.app.viewmodel.user.UserViewModel
import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.core.theme.LocalReduceMotion
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.NavigationStyle
import dev.frost819.newbv.data.datastore.Prefs

/**
 * 主页面框架。
 *
 * 顶部浮动胶囊导航与全宽内容区；推荐、热门和动态可直接切换。
 *
 * 账号和设置入口位于导航两侧，导航与页面共享焦点恢复器。
 *
 * 双击返回退出：首次返回显示 Toast，3 秒内再次返回退出 App。
 *
 * @param navController 导航控制器（跳转设置/登录等页面）。
 */
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    navController: NavController,
    userViewModel: UserViewModel = hiltViewModel(),
) {
    val userUiState by userViewModel.uiState.collectAsStateWithLifecycle()
    val appearance by Prefs.appearanceFlow.collectAsStateWithLifecycle()
    val reduceMotion = LocalReduceMotion.current
    val context = LocalContext.current
    var showUserPanel by remember { mutableStateOf(false) }
    var sideExpanded by rememberSaveable { mutableStateOf(false) }
    var enterSideContent by remember { mutableStateOf(false) }
    val sideContentRequester = remember { FocusRequester() }
    var storedSection by rememberSaveable {
        mutableStateOf(MainSection.fromPreferences(Prefs.homeLeftNavItem, Prefs.firstHomeTopNavItem))
    }
    val navigationPreferences by Prefs.navigationTabsFlow.collectAsStateWithLifecycle()
    val ownerUid by Prefs.uidFlow.collectAsStateWithLifecycle()
    val navigationSections =
        remember(navigationPreferences) {
            navigationSectionsForPreferences(navigationPreferences.configuration, navigationPreferences.homePin)
        }
    // 去掉入口的同一帧也只渲染可达目的地，不向已下架的selected requester发请求。
    val selectedSection = visibleMainSelection(storedSection, navigationSections)
    var entryRequestSerial by rememberSaveable { mutableLongStateOf(0L) }
    val pageStateHolder = rememberSaveableStateHolder()
    val tabRefresh = rememberTabRefreshRegistry()
    SideEffect { tabRefresh.activate(selectedSection.page, selectedSection) }
    val pageTransition = updateTransition(selectedSection.page, label = "main-pages")
    // 与 HomeContent 使用同一路由的 Hilt 实例，其他启动页不提前加载三个首页流。
    val homeViewModel = if (selectedSection.page == LeftNaviItem.Home) hiltViewModel<HomeViewModel>() else null
    var focusInitialized by rememberSaveable { mutableStateOf(false) }
    val navigationFocusRequester = remember { FocusRequester() }
    var previousNavigationStyle by rememberSaveable { mutableStateOf(appearance.navigationStyle) }

    val contentFocusRequesters = remember { LeftNaviItem.entries.associateWith { FocusRequester() } }
    val homeFocusRequester = contentFocusRequesters.getValue(selectedSection.page)
    val focusSaver = rememberFocusSaver()
    val rootBackScope = rememberCoroutineScope()
    val rootBack =
        remember(rootBackScope) {
            RootBackToTopRegistry(rootBackScope) {
                enterSideContent = false
                focusSaver.clearFocusedKey()
                runCatching { navigationFocusRequester.requestFocus() }
            }
        }
    SideEffect { rootBack.activate(selectedSection.page) }
    val phoneInputController = dev.frost819.newbv.app.remote.LocalAppRemoteController.current
    SideEffect { phoneInputController?.setSearchSelected(selectedSection.page == LeftNaviItem.Search) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(rootBack, lifecycle) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) rootBack.cancel()
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            rootBack.cancel()
        }
    }

    LaunchedEffect(navigationSections) {
        if (storedSection !in navigationSections) {
            tabRefresh.cancel()
            storedSection = selectedSection
            entryRequestSerial++
            focusSaver.clearFocusedKey()
            withFrameNanos { }
            runCatching { navigationFocusRequester.requestFocus() }
        }
    }

    // 只在页面建立后恢复焦点，首次启动主动定位当前导航项。
    if (focusInitialized) {
        focusSaver.RestoreFocus()
    }

    val handleBack =
        rememberDoublePressExit(
            onExit = { (context as? android.app.Activity)?.finish() },
            message = "再按一次退出",
            resetKey = { selectedSection to rootBack.identity },
            consumeBack = { rootBack.consumeBack(selectedSection.page) },
        )

    // 已挂载的内容入口优先接收向下操作；入口被回收时交给系统方向搜索。
    val onFocusToContent: () -> Boolean = {
        if (appearance.navigationStyle == NavigationStyle.Side) {
            sideExpanded = false
            enterSideContent = true
            true
        } else {
            runCatching { homeFocusRequester.requestFocus() }.getOrDefault(false)
        }
    }
    RequestMainContentFocus(
        pending = enterSideContent,
        sideExpanded = sideExpanded,
        pageTransition = pageTransition,
        contentFocusRequester = sideContentRequester,
        navigationFocusRequester = navigationFocusRequester,
        onComplete = { enterSideContent = false },
    )

    // 从设置返回时旧的“设置”焦点节点可能随风格切换消失，只在真实风格变化时重定向。
    LaunchedEffect(appearance.navigationStyle) {
        if (previousNavigationStyle != appearance.navigationStyle) {
            previousNavigationStyle = appearance.navigationStyle
            sideExpanded = false
            enterSideContent = false
            withFrameNanos { }
            runCatching { navigationFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(Unit) {
        if (!focusInitialized) {
            focusInitialized = true
            // 丢弃系统启动时自动选择的首个元素，保留启动页偏好。
            focusSaver.clearFocusedKey()
            runCatching { navigationFocusRequester.requestFocus() }
        }
    }

    ResumedBackHandler(handleBack)
    BackHandler(enabled = appearance.navigationStyle == NavigationStyle.Side && sideExpanded) {
        sideExpanded = false
        enterSideContent = true
    }

    CompositionLocalProvider(
        LocalTabRefreshRegistry provides tabRefresh,
        LocalRootBackToTopRegistry provides rootBack,
    ) {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.background,
                                MaterialTheme.colorScheme.surface,
                            ),
                        ),
                    ),
        ) {
            if (selectedSection.page == LeftNaviItem.Personal) {
                AccountBannerSlice(
                    topPhoto = userUiState.topPhoto,
                    part = AccountBannerPart.Header,
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }
            MainNavigationLayout(
                modifier = Modifier.fillMaxSize(),
                style = appearance.navigationStyle,
                sideExpanded = sideExpanded,
                contentEntryBlocked = enterSideContent && !pageTransition.isSettled,
                contentFocusRequester = sideContentRequester,
                onReturnToNavigation = {
                    sideExpanded = true
                    true
                },
                navigation = {
                    MainNavigation(
                        selectedSection = selectedSection,
                        style = appearance.navigationStyle,
                        showTabIcons = appearance.showTabIcons,
                        sideExpanded = sideExpanded,
                        accountName = userUiState.username,
                        onSideExpand = { sideExpanded = true },
                        onSideDismiss = {
                            sideExpanded = false
                            enterSideContent = true
                        },
                        sections = navigationSections,
                        avatar = userUiState.avatar,
                        isLogin = userUiState.isLogin,
                        focusSaver = focusSaver,
                        selectedFocusRequester = navigationFocusRequester,
                        onSelect = { requested ->
                            if (requested.isIndexShortcut) {
                                sideExpanded = false
                                enterSideContent = false
                                navController.openMainIndexShortcut(requested)
                            } else {
                                tabRefresh.activate(requested.page, requested)
                                val targetKey =
                                    requested.homeTab
                                        ?: requested.personalTab?.let {
                                            it to
                                                if (userUiState.isLogin) userUiState.uid else 0L
                                        }
                                        ?: requested.pgcType?.let { it to ownerUid }
                                tabRefresh.prepareTarget(requested.page, targetKey)
                                entryRequestSerial++
                                if (appearance.navigationStyle == NavigationStyle.Side) {
                                    confirmMainSection(
                                        current = selectedSection,
                                        requested = requested,
                                        onRefreshHome = { homeViewModel?.refresh(it) },
                                        onSelect = { storedSection = it },
                                    )
                                } else {
                                    storedSection = requested
                                }
                                if (appearance.navigationStyle == NavigationStyle.Side) {
                                    sideExpanded = false
                                    enterSideContent = true
                                }
                            }
                        },
                        onDoubleClick = { section ->
                            if (!section.isIndexShortcut) {
                                val targetKey =
                                    section.homeTab
                                        ?: section.personalTab?.let {
                                            it to if (userUiState.isLogin) userUiState.uid else 0L
                                        }
                                        ?: section.pgcType?.let { it to ownerUid }
                                tabRefresh.request(section.page, targetKey)
                            }
                        },
                        refreshingSection = selectedSection.takeIf { tabRefresh.isRefreshing(it.page, it.homeTab) },
                        onEnterContent = onFocusToContent,
                        onAccount = {
                            if (userUiState.isLogin) {
                                showUserPanel = true
                            } else {
                                navController.navigate(dev.frost819.newbv.app.ui.navigation.LoginRoute)
                            }
                        },
                        onSettings = { navController.navigate(dev.frost819.newbv.app.ui.navigation.SettingsRoute) },
                    )
                },
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    pageTransition.AnimatedContent(
                        transitionSpec = {
                            val coefficient = 20
                            if (reduceMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else if (targetState.ordinal < initialState.ordinal) {
                                fadeIn() + slideInVertically { -it / coefficient } togetherWith
                                    fadeOut() + slideOutVertically { it / coefficient }
                            } else {
                                fadeIn() + slideInVertically { it / coefficient } togetherWith
                                    fadeOut() + slideOutVertically { -it / coefficient }
                            }
                        },
                    ) { screen ->
                        CompositionLocalProvider(LocalRootBackToTopActive provides (screen == selectedSection.page)) {
                            pageStateHolder.SaveableStateProvider(screen) {
                                when (screen) {
                                    LeftNaviItem.Home ->
                                        HomeContent(
                                            navFocusRequester = contentFocusRequesters.getValue(screen),
                                            navController = navController,
                                            focusSaver = focusSaver,
                                            selectedHomeTab = selectedSection.homeTab,
                                            showTopNavigation = false,
                                            onRefreshFocus = { navigationFocusRequester.requestFocus() },
                                        )
                                    LeftNaviItem.Search -> {
                                        val searchInputViewModel:
                                            dev.frost819.newbv.app.viewmodel.search.SearchInputViewModel =
                                            androidx.hilt.navigation.compose
                                                .hiltViewModel()
                                        dev.frost819.newbv.app.ui.screen.search.SearchInputContent(
                                            viewModel = searchInputViewModel,
                                            phoneInputController = phoneInputController,
                                            focusRequester = contentFocusRequesters.getValue(screen),
                                            focusSaver = focusSaver,
                                            onSearch = { keyword ->
                                                if (lifecycle.currentState == Lifecycle.State.RESUMED) {
                                                    searchInputViewModel.commitSearch(keyword) {
                                                        navController.navigate(
                                                            dev.frost819.newbv.app.ui.navigation
                                                                .SearchResultRoute(keyword = keyword),
                                                        ) { launchSingleTop = true }
                                                    }
                                                }
                                            },
                                        )
                                    }
                                    LeftNaviItem.Personal ->
                                        dev.frost819.newbv.app.ui.screen.personal.PersonalContent(
                                            navFocusRequester = contentFocusRequesters.getValue(screen),
                                            navController = navController,
                                            focusSaver = focusSaver,
                                            requestedTab = selectedSection.personalTab,
                                            requestSerial = entryRequestSerial,
                                        )
                                    LeftNaviItem.UGC ->
                                        dev.frost819.newbv.app.ui.screen.ugc.UgcContent(
                                            navFocusRequester = contentFocusRequesters.getValue(screen),
                                            navController = navController,
                                            focusSaver = focusSaver,
                                        )
                                    LeftNaviItem.PGC ->
                                        dev.frost819.newbv.app.ui.screen.pgc.PgcContent(
                                            navFocusRequester = contentFocusRequesters.getValue(screen),
                                            navController = navController,
                                            focusSaver = focusSaver,
                                            requestedType = selectedSection.pgcType,
                                            requestSerial = entryRequestSerial,
                                        )
                                    LeftNaviItem.Live ->
                                        dev.frost819.newbv.app.ui.screen.live.LiveContent(
                                            navFocusRequester = contentFocusRequesters.getValue(screen),
                                            navController = navController,
                                            focusSaver = focusSaver,
                                        )
                                }
                            }
                        }
                    }
                }
            }
            if (!showUserPanel) HomeUpdatePrompt()
            if (showUserPanel) {
                val userPanelFocusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    runCatching { userPanelFocusRequester.requestFocus() }
                }
                BackHandler { showUserPanel = false }
                Dialog(
                    onDismissRequest = { showUserPanel = false },
                    properties =
                        DialogProperties(
                            usePlatformDefaultWidth = false,
                            dismissOnBackPress = true,
                        ),
                ) {
                    RegisterAppRemoteWindow(onBack = { showUserPanel = false })
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.6f)),
                    ) {
                        UserPanel(
                            modifier =
                                Modifier
                                    .align(Alignment.Center)
                                    .width(400.dp)
                                    .padding(12.dp),
                            focusRequester = userPanelFocusRequester,
                            onHide = { showUserPanel = false },
                            onGoUserSwitch = {
                                showUserPanel = false
                                navController.navigate(dev.frost819.newbv.app.ui.navigation.UserSwitchRoute)
                            },
                            onGoFollowList = {
                                showUserPanel = false
                                val uid = userUiState.uid
                                if (uid != 0L) {
                                    navController.navigate(
                                        dev.frost819.newbv.app.ui.navigation
                                            .FollowRoute(mid = uid),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** 侧边导航保留再次确认刷新首页项的既有行为；顶部使用统一双击刷新。 */
internal fun confirmMainSection(
    current: MainSection,
    requested: MainSection,
    onRefreshHome: (HomeTopNavItem) -> Unit,
    onSelect: (MainSection) -> Unit,
) {
    if (current == requested) requested.homeTab?.let(onRefreshHome)
    onSelect(requested)
}

/** 找影片是已有真实索引路由的快捷动作；返回保留原内容选中，焦点由当前导航布局恢复。 */
internal fun NavController.openMainIndexShortcut(section: MainSection): Boolean {
    if (!section.isIndexShortcut) return false
    navigate(PgcIndexRoute(type = PgcType.Movie.name)) { launchSingleTop = true }
    return true
}
