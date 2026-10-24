package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import dev.frost819.newbv.app.ui.component.FocusSaver
import dev.frost819.newbv.app.ui.component.LocalRootBackToTopActive
import dev.frost819.newbv.app.ui.component.LocalTabRefreshRegistry
import dev.frost819.newbv.app.ui.component.LoginRequiredPrompt
import dev.frost819.newbv.app.ui.component.RegisterTabRefresh
import dev.frost819.newbv.app.ui.component.openLogin
import dev.frost819.newbv.app.ui.component.rememberShortcutTabSelection
import dev.frost819.newbv.app.ui.navigation.FollowRoute
import dev.frost819.newbv.app.ui.navigation.LoginRoute
import dev.frost819.newbv.app.ui.navigation.SettingsRoute
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.screen.course.MyCoursesScreen
import dev.frost819.newbv.app.viewmodel.course.MyCoursesViewModel
import dev.frost819.newbv.app.viewmodel.personal.PersonalViewModel
import dev.frost819.newbv.app.viewmodel.user.UserViewModel
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonType
import dev.frost819.newbv.data.datastore.LeftNaviItem
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import dev.frost819.newbv.data.datastore.Prefs
import kotlinx.coroutines.launch

/**
 * 个人页：左侧账户与导航面板，右侧个人收藏内容。
 *
 * 保留首选项中的默认栏目及排序，所有栏目复用既有加载、分页和操作逻辑。
 * 菜单键与侧栏原确认动作共享当前栏目刷新事务；课程独立分流，保留收藏夹与追番筛选。
 * 右方向键从侧栏进入内容，共享 MainScreen 的焦点恢复器。
 *
 * @param navFocusRequester 侧栏当前栏目入口，由 MainScreen 传入。
 * @param navController 导航控制器。
 * @param focusSaver MainScreen 共享的焦点恢复器。
 * @param viewModel 个人内容 ViewModel。
 * @param userViewModel 当前账户 ViewModel。
 */
@Composable
fun PersonalContent(
    navFocusRequester: FocusRequester,
    navController: NavController,
    focusSaver: FocusSaver,
    viewModel: PersonalViewModel = hiltViewModel(),
    userViewModel: UserViewModel = hiltViewModel(),
    coursesViewModel: MyCoursesViewModel = hiltViewModel(),
    requestedTab: PersonalTopNavItem? = null,
    requestSerial: Long = 0L,
) {
    val firstTab = remember { Prefs.firstPersonalTopNavItem }
    var selectedTab by rememberShortcutTabSelection(firstTab, requestedTab, requestSerial) { tab, changed ->
        if (changed) tab.followingEntryType?.let { viewModel.selectFollowingSection(it, force = true) }
    }
    val account by userViewModel.uiState.collectAsStateWithLifecycle()
    val contentFocusRequester = remember { FocusRequester() }
    val reorderedItems = remember(firstTab) { personalSectionsForPreference(firstTab) }
    val refreshRegistry = LocalTabRefreshRegistry.current
    val refreshScope = rememberCoroutineScope()
    val ownerUid = if (account.isLogin) account.uid else 0L
    LaunchedEffect(ownerUid) {
        // Home 留在登录页的返回栈中，需为最初未登录的 ViewModel 补上首次个人内容加载。
        if (ownerUid > 0L && !viewModel.uiState.value.isLogin) {
            viewModel.loadToView()
            viewModel.loadHistory()
            viewModel.loadFavoriteFolders()
            viewModel.loadFollowingSeasons()
        }
    }
    val refreshTarget = selectedTab
    val contentKey = refreshTarget to ownerUid
    RegisterTabRefresh(owner = LeftNaviItem.Personal, contentKey = contentKey) {
        if (refreshTarget == PersonalTopNavItem.Courses) {
            coursesViewModel.refreshForUser(ownerUid)
        } else {
            viewModel.refreshForUser(refreshTarget)
        }
    }

    val refreshTab: (PersonalTopNavItem) -> Unit = { tab ->
        if (refreshRegistry != null) {
            refreshRegistry.request(
                LeftNaviItem.Personal,
                contentKey = tab to ownerUid,
            )
        } else {
            refreshScope.launch {
                if (tab == PersonalTopNavItem.Courses) {
                    coursesViewModel.refreshForUser(ownerUid)
                } else {
                    viewModel.refreshForUser(tab)
                }
            }
        }
    }

    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .personalMenuRefresh {
                    refreshTab(selectedTab)
                    navFocusRequester.requestFocus()
                },
    ) {
        PersonalSidebar(
            account = account,
            selectedTab = selectedTab,
            items = reorderedItems,
            focusSaver = focusSaver,
            navFocusRequester = navFocusRequester,
            onSelect = { item ->
                if (item != selectedTab) {
                    refreshRegistry?.cancel()
                    item.followingEntryType?.let { viewModel.selectFollowingSection(it, force = true) }
                    selectedTab = item
                }
            },
            onRefresh = refreshTab,
            onAccountClick = {
                if (account.isLogin) {
                    navController.navigate(UserSpaceRoute(mid = account.uid, name = account.username))
                } else {
                    navController.navigate(LoginRoute)
                }
            },
            onEnterContent = { contentFocusRequester.requestFocus() },
            onSettingsClick = navController::openPersonalSettings,
            onFollowingClick = { navController.openPersonalFollowing(account.uid) },
        )
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .focusRequester(contentFocusRequester)
                    .focusGroup(),
        ) {
            AnimatedContent(
                targetState = selectedTab,
                label = "personal-animated-content",
                transitionSpec = { fadeIn() togetherWith fadeOut() },
            ) { screen ->
                CompositionLocalProvider(
                    LocalRootBackToTopActive provides (LocalRootBackToTopActive.current && screen == selectedTab),
                ) {
                    if (!account.isLogin) {
                        LoginRequiredPrompt(
                            focusSaver = focusSaver,
                            focusKey = "personal_${screen.name}_login",
                            onLogin = navController::openLogin,
                        )
                    } else {
                        when (screen) {
                            PersonalTopNavItem.Courses ->
                                MyCoursesScreen(
                                    ownerUid = if (account.isLogin) account.uid else 0L,
                                    viewModel = coursesViewModel,
                                    navController = navController,
                                    focusSaver = focusSaver,
                                )
                            PersonalTopNavItem.ToView ->
                                ToViewScreen(
                                    viewModel = viewModel,
                                    navController = navController,
                                    focusSaver = focusSaver,
                                )
                            PersonalTopNavItem.History ->
                                HistoryScreen(
                                    viewModel = viewModel,
                                    navController = navController,
                                    focusSaver = focusSaver,
                                )
                            PersonalTopNavItem.Favorite ->
                                FavoriteScreen(
                                    viewModel = viewModel,
                                    navController = navController,
                                    focusSaver = focusSaver,
                                )
                            PersonalTopNavItem.FollowingSeason, PersonalTopNavItem.FollowingCinema ->
                                FollowingSeasonScreen(
                                    entryType = screen.followingEntryType ?: FollowingSeasonType.Bangumi,
                                    viewModel = viewModel,
                                    navController = navController,
                                    focusSaver = focusSaver,
                                )
                        }
                    }
                }
            }
        }
    }
}

/** 子页面优先处理菜单键，未消费的菜单操作仍刷新当前个人栏目。 */
internal fun Modifier.personalMenuRefresh(onRefresh: () -> Unit): Modifier =
    onKeyEvent { event ->
        if (event.key == Key.Menu && event.type == KeyEventType.KeyUp) {
            onRefresh()
            true
        } else {
            false
        }
    }

/** 个人侧栏的设置动作复用全局真实路由，并避免重复叠加设置页面。 */
internal fun NavController.openPersonalSettings() {
    navigate(SettingsRoute) { launchSingleTop = true }
}

/** 个人关注统计复用已注册的真实关注列表路由，重复确认不会叠加同页。 */
internal fun NavController.openPersonalFollowing(ownerUid: Long) {
    if (ownerUid <= 0L) return
    navigate(FollowRoute(mid = ownerUid)) { launchSingleTop = true }
}
