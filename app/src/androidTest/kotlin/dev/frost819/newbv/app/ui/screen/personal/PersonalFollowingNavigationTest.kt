package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.data.AccountUiState
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.navigation.FollowRoute
import dev.frost819.newbv.app.ui.navigation.HomeRoute
import dev.frost819.newbv.app.ui.navigation.UserSpaceRoute
import dev.frost819.newbv.app.ui.screen.user.FollowContent
import dev.frost819.newbv.app.viewmodel.user.FollowUiState
import dev.frost819.newbv.biliapi.entity.user.FollowedUser
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.core.theme.ThemeMode
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 遥控器打开真实类型 FollowRoute，并验证 UP 空间与侧栏的两层返回焦点。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PersonalFollowingNavigationTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun followingStatisticOpensOwnerRouteAndBothBackStepsRestoreTheRightFocus() {
        var openedOwner: Long? = null
        var openedUser: Long? = null
        val owner = 104207721L
        val users = listOf(FollowedUser(101L, "UP一", "", "签名一"), FollowedUser(202L, "UP二", "", "签名二"))
        rule.setContent {
            BVTheme(themeMode = ThemeMode.Dark) {
                val navController = rememberNavController()
                NavHost(navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        var selected by rememberSaveable { mutableStateOf(PersonalTopNavItem.History) }
                        val saver = rememberFocusSaver()
                        saver.RestoreFocus()
                        PersonalSidebar(
                            account =
                                AccountUiState(
                                    isLogin = true,
                                    uid = owner,
                                    username = "测试用户",
                                    following = 130,
                                    vipLabel = "年度大会员",
                                ),
                            selectedTab = selected,
                            items = personalSectionsForPreference(PersonalTopNavItem.History),
                            focusSaver = saver,
                            navFocusRequester = remember { FocusRequester() },
                            onSelect = { selected = it },
                            onRefresh = {},
                            onAccountClick = {},
                            onEnterContent = { false },
                            onSettingsClick = {},
                            onFollowingClick = { navController.openPersonalFollowing(owner) },
                        )
                    }
                    composable<FollowRoute> { entry ->
                        val route = entry.toRoute<FollowRoute>()
                        openedOwner = route.mid
                        FollowContent(
                            state = FollowUiState(mid = route.mid, users = users),
                            focusSaver = rememberFocusSaver(),
                            onBack = { navController.popBackStack() },
                            onRetry = {},
                            onUserClick = { user ->
                                navController.navigate(
                                    UserSpaceRoute(mid = user.mid, name = user.name, face = user.avatar),
                                )
                            },
                        )
                    }
                    composable<UserSpaceRoute> { entry ->
                        val route = entry.toRoute<UserSpaceRoute>()
                        openedUser = route.mid
                        Text("UP空间：${route.mid}")
                    }
                }
            }
        }
        rule.onNodeWithText("大会员").assertIsDisplayed()
        rule.onNodeWithText("年度大会员").assertDoesNotExist()
        rule
            .onNodeWithTag("personal_following")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithTag("follow_screen").assertIsDisplayed()
        rule.runOnIdle { assertThat(openedOwner).isEqualTo(owner) }
        waitForFocus("follow_user_101")

        rule
            .onNodeWithTag("follow_user_202")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText("UP空间：202").assertIsDisplayed()
        rule.runOnIdle { assertThat(openedUser).isEqualTo(202L) }
        pressBack()
        waitForFocus("follow_user_202")
        pressBack()
        waitForFocus("personal_following")
        rule.onNodeWithText("历史记录").assertIsSelected()
    }

    private fun waitForFocus(tag: String) {
        rule.waitUntil(5_000L) {
            runCatching {
                rule
                    .onNodeWithTag(
                        tag,
                    ).fetchSemanticsNode()
                    .config[SemanticsProperties.Focused]
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(tag).assertIsFocused().assertIsDisplayed()
    }
}
