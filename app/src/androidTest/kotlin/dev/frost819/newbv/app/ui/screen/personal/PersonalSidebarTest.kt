package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.data.AccountUiState
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.core.theme.BVTheme
import dev.frost819.newbv.data.datastore.PersonalTopNavItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 验证个人侧栏真实账户信息、栏目选择、共享焦点和右键进入内容。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PersonalSidebarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val account =
        AccountUiState(
            isLogin = true,
            uid = 12345L,
            username = "测试用户",
            level = 5,
            coins = 1828f,
            following = 130,
            follower = 1,
            vipLabel = "大会员",
        )

    private fun setContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
    }

    @Test
    fun displaysRealAccountDetailsAndFourSections() {
        setContent {
            PersonalSidebar(
                account = account,
                selectedTab = PersonalTopNavItem.History,
                items = PersonalTopNavItem.entries,
                focusSaver = rememberFocusSaver(),
                navFocusRequester = remember { FocusRequester() },
                onSelect = {},
                onRefresh = {},
                onSettingsClick = {},
                onFollowingClick = {},
                onAccountClick = {},
                onEnterContent = { false },
            )
        }

        composeRule.onNodeWithText("测试用户").assertIsDisplayed()
        composeRule.onNodeWithText("LV.5").assertIsDisplayed()
        composeRule.onNodeWithText("大会员").assertIsDisplayed()
        composeRule.onNodeWithText("1,828").assertIsDisplayed()
        composeRule.onNodeWithText("130").assertIsDisplayed()
        composeRule.onNodeWithText("1").assertIsDisplayed()
        composeRule.onNodeWithText("硬币").assertIsDisplayed()
        composeRule.onNodeWithText("关注").assertIsDisplayed()
        composeRule.onNodeWithText("粉丝").assertIsDisplayed()
        composeRule.onNodeWithText("稍后再看").assertIsDisplayed()
        composeRule.onNodeWithText("历史记录").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithText("收藏与订阅").assertIsDisplayed()
        composeRule.onNodeWithText("我的追番").assertIsDisplayed()
    }

    @Test
    fun followingTargetHasRealPaddingAndStatisticsStayAligned() {
        var opened = 0
        composeRule.setContent {
            BVTheme(density = 2f, reduceMotion = true) {
                PersonalSidebar(
                    account = account,
                    selectedTab = PersonalTopNavItem.History,
                    items = PersonalTopNavItem.entries,
                    focusSaver = rememberFocusSaver(),
                    navFocusRequester = remember { FocusRequester() },
                    onSelect = {},
                    onRefresh = {},
                    onSettingsClick = {},
                    onFollowingClick = { opened++ },
                    onAccountClick = {},
                    onEnterContent = { false },
                )
            }
        }
        val following = composeRule.onNodeWithTag("personal_following")
        val target = following.fetchSemanticsNode().boundsInRoot
        val values =
            listOf("1,828", "130", "1").map {
                composeRule.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            }
        val labels =
            listOf("硬币", "关注", "粉丝").map {
                composeRule.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            }
        // The actual input target surrounds both text rows; the white paint alone is insufficient.
        assertThat(values[1].left - target.left).isAtLeast(12f)
        assertThat(target.right - values[1].right).isAtLeast(12f)
        assertThat(labels[1].left - target.left).isAtLeast(12f)
        assertThat(target.right - labels[1].right).isAtLeast(12f)
        assertThat(values[1].top - target.top).isAtLeast(12f)
        assertThat(target.bottom - labels[1].bottom).isAtLeast(12f)
        assertThat(target.width).isAtLeast(96f)
        assertThat(target.height).isAtLeast(96f)
        values.forEachIndexed { index, bounds ->
            assertThat(bounds.top).isWithin(1f).of(values[0].top)
            assertThat(labels[index].top).isWithin(1f).of(labels[0].top)
            assertThat(bounds.center.x).isWithin(1f).of(labels[index].center.x)
        }
        assertThat(labels[1].center.x - labels[0].center.x)
            .isWithin(1f)
            .of(labels[2].center.x - labels[1].center.x)
        following.performTouchInput { click(Offset(4f, center.y)) }
        following.assertIsFocused()
        composeRule.runOnIdle { assertThat(opened).isEqualTo(1) }
        following.performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.runOnIdle { assertThat(opened).isEqualTo(2) }
    }

    @Test
    fun unavailableStatisticsShowEllipsisWithoutZeroOrExperienceFallback() {
        setContent {
            PersonalSidebar(
                account = account.copy(coins = null, following = null, follower = null),
                selectedTab = PersonalTopNavItem.History,
                items = PersonalTopNavItem.entries,
                focusSaver = rememberFocusSaver(),
                navFocusRequester = remember { FocusRequester() },
                onSelect = {},
                onRefresh = {},
                onSettingsClick = {},
                onFollowingClick = {},
                onAccountClick = {},
                onEnterContent = { false },
            )
        }

        // 账户卡片会合并子语义，统计占位符需在未合并树中逐项验证。
        val placeholders = composeRule.onAllNodesWithText("…", useUnmergedTree = true)
        placeholders.assertCountEquals(3)
        repeat(3) { placeholders[it].assertIsDisplayed() }
        composeRule.onAllNodesWithText("0", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithText("经验", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun currentAccountBannerIsRenderedWhenTheExistingApiProvidesIt() {
        setContent {
            PersonalSidebar(
                account = account.copy(topPhoto = "https://example.com/real-banner.png"),
                selectedTab = PersonalTopNavItem.History,
                items = PersonalTopNavItem.entries,
                focusSaver = rememberFocusSaver(),
                navFocusRequester = remember { FocusRequester() },
                onSelect = {},
                onRefresh = {},
                onSettingsClick = {},
                onFollowingClick = {},
                onAccountClick = {},
                onEnterContent = { false },
            )
        }

        composeRule.onNodeWithContentDescription("账户空间头图").assertIsDisplayed()
    }

    @Test
    fun loggedOutAccountOffersLoginWithoutInventedStatistics() {
        var accountOpened = false
        setContent {
            PersonalSidebar(
                account = AccountUiState(),
                selectedTab = PersonalTopNavItem.ToView,
                items = PersonalTopNavItem.entries,
                focusSaver = rememberFocusSaver(),
                navFocusRequester = remember { FocusRequester() },
                onSelect = {},
                onRefresh = {},
                onSettingsClick = {},
                onFollowingClick = {},
                onAccountClick = { accountOpened = true },
                onEnterContent = { false },
            )
        }

        composeRule.onNodeWithText("登录哔哩哔哩").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("UID 0").assertDoesNotExist()
        composeRule.runOnIdle { assertThat(accountOpened).isTrue() }
    }

    @Test
    fun selectedSectionReceivesEntryFocusAndRightKeyEntersContent() {
        val entryFocusRequester = FocusRequester()
        var enteredContent = false
        var refreshedTab: PersonalTopNavItem? = null
        setContent {
            var selectedTab by remember { mutableStateOf(PersonalTopNavItem.History) }
            PersonalSidebar(
                account = account,
                selectedTab = selectedTab,
                items = PersonalTopNavItem.entries,
                focusSaver = rememberFocusSaver(),
                navFocusRequester = entryFocusRequester,
                onSelect = { selectedTab = it },
                onRefresh = { refreshedTab = it },
                onSettingsClick = {},
                onFollowingClick = {},
                onAccountClick = {},
                onEnterContent = {
                    enteredContent = true
                    true
                },
            )
        }
        composeRule.runOnIdle { entryFocusRequester.requestFocus() }
        composeRule.onNodeWithText("历史记录").assertIsFocused()
        composeRule.onNodeWithText("历史记录").performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        composeRule.runOnIdle { assertThat(enteredContent).isTrue() }

        composeRule
            .onNodeWithText("收藏与订阅")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .performClick()
        composeRule.onNodeWithText("收藏与订阅").assertIsSelected()
        composeRule.runOnIdle { assertThat(refreshedTab).isEqualTo(PersonalTopNavItem.Favorite) }
    }

    @Test
    fun cinemaSectionIsIndependentAndSettingsDoesNotSelectAContentTab() {
        val selected = mutableStateOf(PersonalTopNavItem.FollowingSeason)
        var openedSettings = 0
        setContent {
            PersonalSidebar(
                account = account,
                selectedTab = selected.value,
                items = personalSectionsForPreference(PersonalTopNavItem.ToView),
                focusSaver = rememberFocusSaver(),
                navFocusRequester = remember { FocusRequester() },
                onSelect = { selected.value = it },
                onRefresh = {},
                onAccountClick = {},
                onEnterContent = { false },
                onSettingsClick = { openedSettings++ },
                onFollowingClick = {},
            )
        }
        composeRule.onNodeWithText("我的追剧").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        composeRule.runOnIdle { assertThat(selected.value).isEqualTo(PersonalTopNavItem.FollowingCinema) }
        composeRule.onNodeWithText("设置").performSemanticsAction(SemanticsActions.RequestFocus) { it() }.performClick()
        composeRule.runOnIdle {
            assertThat(openedSettings).isEqualTo(1)
            assertThat(selected.value).isEqualTo(PersonalTopNavItem.FollowingCinema)
        }
    }
}
