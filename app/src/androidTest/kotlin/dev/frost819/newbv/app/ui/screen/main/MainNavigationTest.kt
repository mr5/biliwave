package dev.frost819.newbv.app.ui.screen.main

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.data.datastore.HomeTopNavItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 全局导航的页面选择、账号设置入口与方向键行为。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MainNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pinnedHomeTab_isRenderedFirstAndStillSelectsItsMatchingDestination() {
        var selected: MainSection? = null
        composeRule.setContent {
            BVTheme {
                MainNavigation(
                    selectedSection = MainSection.Dynamics,
                    sections = MainSection.orderedForPreferences(HomeTopNavItem.Dynamics),
                    avatar = "",
                    isLogin = false,
                    focusSaver = rememberFocusSaver(),
                    selectedFocusRequester = remember { FocusRequester() },
                    onSelect = { selected = it },
                    onEnterContent = { false },
                    onAccount = {},
                    onSettings = {},
                )
            }
        }
        val dynamicLeft =
            composeRule
                .onNodeWithText("动态")
                .fetchSemanticsNode()
                .boundsInRoot.left
        val recommendLeft =
            composeRule
                .onNodeWithText("推荐")
                .fetchSemanticsNode()
                .boundsInRoot.left
        val popularLeft =
            composeRule
                .onNodeWithText("热门")
                .fetchSemanticsNode()
                .boundsInRoot.left
        assertThat(dynamicLeft).isLessThan(recommendLeft)
        assertThat(recommendLeft).isLessThan(popularLeft)
        composeRule.onNodeWithText("动态").assertIsSelected().performClick()
        composeRule.runOnIdle { assertThat(selected).isEqualTo(MainSection.Dynamics) }
    }

    @Test
    fun navigation_keepsEveryDestinationAndAccountActionReachable() {
        var selected = MainSection.Recommend
        var accountCalls = 0
        var settingsCalls = 0
        composeRule.setContent {
            var section by remember { mutableStateOf(MainSection.Recommend) }
            BVTheme {
                MainNavigation(
                    selectedSection = section,
                    avatar = "",
                    isLogin = false,
                    focusSaver = rememberFocusSaver(),
                    selectedFocusRequester = remember { FocusRequester() },
                    onSelect = {
                        section = it
                        selected = it
                    },
                    onEnterContent = { false },
                    onAccount = { accountCalls++ },
                    onSettings = { settingsCalls++ },
                )
            }
        }
        MainSection.legacySections.filter { it != MainSection.Search }.forEach { section ->
            composeRule.onNodeWithText(section.label).assertIsDisplayed().performClick()
            composeRule.runOnIdle { assertThat(selected).isEqualTo(section) }
            composeRule.onNodeWithText(section.label).assertIsSelected()
        }
        composeRule.onNodeWithContentDescription("搜索").performClick()
        composeRule.runOnIdle { assertThat(selected).isEqualTo(MainSection.Search) }
        composeRule.onNodeWithContentDescription("登录").performClick()
        composeRule.onNodeWithContentDescription("设置").performClick()
        composeRule.runOnIdle {
            assertThat(accountCalls).isEqualTo(1)
            assertThat(settingsCalls).isEqualTo(1)
        }
    }

    @Test
    fun increasedInterfaceScale_keepsEndAndStartActionsReachable() {
        var settingsCalls = 0
        var selected = MainSection.Recommend
        composeRule.setContent {
            BVTheme(density = 4f) {
                MainNavigation(
                    selectedSection = MainSection.Recommend,
                    avatar = "",
                    isLogin = false,
                    focusSaver = rememberFocusSaver(),
                    selectedFocusRequester = remember { FocusRequester() },
                    onSelect = { selected = it },
                    onEnterContent = { false },
                    onAccount = {},
                    onSettings = { settingsCalls++ },
                )
            }
        }
        composeRule
            .onNodeWithContentDescription("设置")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule
            .onNodeWithText("推荐")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.runOnIdle {
            assertThat(settingsCalls).isEqualTo(1)
            assertThat(selected).isEqualTo(MainSection.Recommend)
        }
    }

    @Test
    fun down_requestsContentAndRecordsNavigationFocus() {
        var entered = 0
        composeRule.setContent {
            BVTheme {
                MainNavigation(
                    selectedSection = MainSection.Recommend,
                    avatar = "",
                    isLogin = false,
                    focusSaver = rememberFocusSaver(),
                    selectedFocusRequester = remember { FocusRequester() },
                    onSelect = {},
                    onEnterContent = {
                        entered++
                        true
                    },
                    onAccount = {},
                    onSettings = {},
                )
            }
        }
        composeRule.onNodeWithText("推荐").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNodeWithText("推荐").assertIsFocused()
        composeRule.onNodeWithText("推荐").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.runOnIdle { assertThat(entered).isEqualTo(1) }
    }
}
