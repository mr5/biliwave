package dev.frost819.newbv.app.ui.screen.personal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.viewmodel.personal.PersonalUiState
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonStatus
import dev.frost819.newbv.biliapi.entity.season.FollowingSeasonType
import dev.frost819.newbv.core.theme.BVTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 空追番列表保留筛选能力，个人页菜单分发允许子页面优先处理。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class FollowingSeasonContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun emptyResults_canChangeTypeAndStatusInsteadOfLosingTheFilterEntry() {
        var appliedType: FollowingSeasonType? = null
        var appliedStatus: FollowingSeasonStatus? = null
        var loadRequests = 0
        composeRule.setContent {
            BVTheme {
                FollowingSeasonContent(
                    state = PersonalUiState(followingLoaded = true),
                    focusSaver = rememberFocusSaver(),
                    onLoadMore = { loadRequests++ },
                    onSeasonClick = {},
                    onFilterChange = { type, status ->
                        appliedType = type
                        appliedStatus = status
                    },
                )
            }
        }
        composeRule.onNodeWithText("没有追番").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("筛选").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("影视").performClick()
        composeRule.onNodeWithText("想看").performClick()
        composeRule.onNodeWithText("确定").performClick()
        composeRule.onNodeWithContentDescription("筛选").assertIsDisplayed()
        composeRule.runOnIdle {
            assertThat(appliedType).isEqualTo(FollowingSeasonType.Cinema)
            assertThat(appliedStatus).isEqualTo(FollowingSeasonStatus.Want)
            assertThat(loadRequests).isEqualTo(0)
        }
    }

    @Test
    fun followingMenu_opensFilterBeforeTheParentCanRefresh() {
        var refreshed = 0
        composeRule.setContent {
            BVTheme {
                Box(Modifier.fillMaxSize().personalMenuRefresh { refreshed++ }) {
                    FollowingSeasonContent(
                        state = PersonalUiState(followingLoaded = true),
                        focusSaver = rememberFocusSaver(),
                        onLoadMore = {},
                        onSeasonClick = {},
                        onFilterChange = { _, _ -> },
                    )
                }
            }
        }
        composeRule
            .onNodeWithContentDescription("筛选")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .performKeyInput { pressKey(Key.Menu) }
        composeRule.onNodeWithText("类型").assertIsDisplayed()
        composeRule.onNodeWithText("状态").assertIsDisplayed()
        composeRule.runOnIdle { assertThat(refreshed).isEqualTo(0) }
    }

    @Test
    fun otherPersonalContent_keepsOneRefreshPerMenuPress() {
        var refreshed = 0
        composeRule.setContent {
            BVTheme {
                Box(Modifier.fillMaxSize().personalMenuRefresh { refreshed++ }) {
                    Button(onClick = {}) { Text("个人内容") }
                }
            }
        }
        composeRule
            .onNodeWithText("个人内容")
            .performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            .performKeyInput { pressKey(Key.Menu) }
        composeRule.runOnIdle { assertThat(refreshed).isEqualTo(1) }
    }

    @Test
    fun cinemaEmptyStateRetainsAllTypeAndStatusFilters() {
        var appliedType: FollowingSeasonType? = null
        var appliedStatus: FollowingSeasonStatus? = null
        composeRule.setContent {
            BVTheme {
                FollowingSeasonContent(
                    state =
                        PersonalUiState(
                            followingType = FollowingSeasonType.Cinema,
                            followingSection = FollowingSeasonType.Cinema,
                            followingLoaded = true,
                        ),
                    focusSaver = rememberFocusSaver(),
                    onLoadMore = {},
                    onSeasonClick = {},
                    onFilterChange = { type, status ->
                        appliedType = type
                        appliedStatus = status
                    },
                )
            }
        }
        composeRule.onNodeWithText("追剧").assertIsDisplayed()
        composeRule.onNodeWithText("没有追剧").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("筛选").performClick()
        listOf("番剧", "影视", "全部", "想看", "在看", "看过").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
        composeRule.onNodeWithText("番剧").performClick()
        composeRule.onNodeWithText("看过").performClick()
        composeRule.onNodeWithText("确定").performClick()
        composeRule.runOnIdle {
            assertThat(appliedType).isEqualTo(FollowingSeasonType.Bangumi)
            assertThat(appliedStatus).isEqualTo(FollowingSeasonStatus.Watched)
        }
    }

    @Test
    fun cinemaLoadingDoesNotShowSuccessfulEmptyState() {
        val state =
            mutableStateOf(
                PersonalUiState(
                    followingType = FollowingSeasonType.Cinema,
                    followingSection = FollowingSeasonType.Cinema,
                    followingLoading = true,
                ),
            )
        composeRule.setContent {
            BVTheme {
                FollowingSeasonContent(state.value, rememberFocusSaver(), {}, {}, { _, _ -> })
            }
        }
        composeRule.onNodeWithContentDescription("筛选").assertIsDisplayed()
        composeRule.onNodeWithText("没有追剧").assertDoesNotExist()
        composeRule.runOnIdle {
            state.value = state.value.copy(followingLoading = false, followingLoaded = true, followingHasMore = false)
        }
        composeRule.onNodeWithText("没有追剧").assertIsDisplayed()
    }
}
