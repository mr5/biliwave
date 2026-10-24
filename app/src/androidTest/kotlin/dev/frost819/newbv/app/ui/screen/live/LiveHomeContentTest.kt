package dev.frost819.newbv.app.ui.screen.live

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.livecard.LiveRoomCardData
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.viewmodel.live.LiveHomeUiState
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaChild
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaEntrance
import dev.frost819.newbv.biliapi.http.entity.live.LiveAreaParent
import dev.frost819.newbv.core.theme.BVTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 本地房间fixture覆盖分类切换的空加载过程，不以保留旧房间掩盖滚动钳位。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class LiveHomeContentTest {
    @get:Rule val rule = createComposeRule()
    private val state = mutableStateOf(initialState())
    private lateinit var grid: LazyGridState
    private lateinit var scope: CoroutineScope
    private val selections = mutableListOf<Pair<Int, Int>>()
    private val plays = mutableListOf<Long>()
    private var reloads = 0
    private var loads = 0
    private var logins = 0

    @Test
    fun guestFollowSectionShowsReachableLoginInsteadOfErrorAndKeepsPublicContent() {
        state.value = initialState().copy(followLoginRequired = true, followError = true, followItems = emptyList())
        setContent()
        rule.onNodeWithText("登录后查看关注的直播").assertIsDisplayed()
        rule.onNodeWithText("加载失败").assertDoesNotExist()
        rule.onNodeWithTag("live_home_login").performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        rule.onNodeWithTag("live_home_login").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(logins).isEqualTo(1) }
        rule.onNodeWithTag("live_home_login").performTouchInput { click() }
        rule.runOnIdle { assertThat(logins).isEqualTo(2) }
        rule.onNodeWithTag("live_area_selector").assertExists()
        rule.runOnIdle { assertThat(state.value.recommendItems).hasSize(40) }
    }

    @Test
    fun parentSelectionKeepsViewportThroughEmptyPendingAndShortSuccessThenEntersRealRoom() {
        setContent()
        focusCategories()
        rule.onNodeWithTag("live_parent_0").performKeyInput { pressKey(Key.DirectionRight) }
        rule.onNodeWithTag("live_parent_10").assertIsFocused()
        val before = position()
        rule.mainClock.autoAdvance = false
        try {
            rule.onNodeWithTag("live_parent_10").performKeyInput { pressKey(Key.DirectionCenter) }
            assertStableFrames(before)
            rule.runOnIdle {
                assertThat(selections).containsExactly(10 to 0)
                assertThat(state.value.recommendLoading).isTrue()
                assertThat(state.value.recommendItems).isEmpty()
            }
            rule.onNodeWithTag("live_cover_100").assertDoesNotExist()
            rule.runOnIdle {
                state.value =
                    state.value.copy(
                        recommendItems = listOf(room(1_000), room(1_001)),
                        recommendLoading = false,
                        recommendHasMore = false,
                    )
            }
            assertStableFrames(before)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.onNodeWithTag("live_parent_10").performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithTag("live_child_10_9").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithTag("live_cover_1000").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(plays).containsExactly(1_000L) }
    }

    @Test
    fun recommendedChildKeepsViewportThroughEmptyPendingAndErrorWithReachableRetry() {
        setContent()
        focusCategories()
        rule.onNodeWithTag("live_parent_0").performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithTag("live_child_0_9").assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        rule.onNodeWithTag("live_child_0_18").assertIsFocused()
        val before = position()
        rule.mainClock.autoAdvance = false
        try {
            rule.onNodeWithTag("live_child_0_18").performKeyInput { pressKey(Key.DirectionCenter) }
            assertStableFrames(before)
            rule.runOnIdle {
                assertThat(selections).containsExactly(0 to 18)
                assertThat(state.value.recommendLoading).isTrue()
                assertThat(state.value.recommendItems).isEmpty()
                state.value = state.value.copy(recommendLoading = false, recommendError = true)
            }
            assertStableFrames(before)
            rule.onNodeWithTag("live_cover_100").assertDoesNotExist()
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.onNodeWithTag("live_child_0_18").performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText("重试").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.runOnIdle { assertThat(reloads).isEqualTo(1) }
    }

    @Test
    fun paginationObservesUpdatedStateInsteadOfFirstCompositionSnapshot() {
        setContent()
        rule.onNodeWithTag("live_home_grid").performScrollToIndex(44)
        rule.runOnIdle { assertThat(loads).isEqualTo(0) }
        rule.runOnIdle { state.value = state.value.copy(recommendHasMore = true) }
        rule.waitUntil(5_000) { loads == 1 }
        rule.runOnIdle { assertThat(state.value.recommendHasMore).isFalse() }
    }

    private fun setContent() {
        rule.setContent {
            grid = rememberLazyGridState()
            scope = rememberCoroutineScope()
            BVTheme(density = 2f, reduceMotion = true) {
                LiveHomeContent(
                    state = state.value,
                    navFocusRequester = remember { FocusRequester() },
                    focusSaver = rememberFocusSaver(),
                    onSelectArea = { parent, area ->
                        val previous = state.value
                        if (previous.selectedParentAreaId != parent || previous.selectedAreaId != area) {
                            selections += parent to area
                            state.value =
                                previous.copy(
                                    selectedParentAreaId = parent,
                                    selectedAreaId = area,
                                    recommendItems = emptyList(),
                                    recommendLoading = true,
                                    recommendError = false,
                                    recommendHasMore = true,
                                )
                        }
                    },
                    onMoreClick = {},
                    onLogin = { logins++ },
                    onRoomClick = { plays += it.roomId },
                    onLoadMore = {
                        loads++
                        state.value = state.value.copy(recommendHasMore = false)
                    },
                    onReloadFeed = { reloads++ },
                    onRefresh = {},
                    gridState = grid,
                )
            }
        }
    }

    private fun focusCategories() {
        var scrolled = false
        rule.runOnIdle {
            scope.launch {
                // Header + four follow rooms precede the fixed selector.
                grid.scrollToItem(5)
                scrolled = true
            }
        }
        rule.waitUntil(5_000) { scrolled }
        rule.onNodeWithTag("live_parent_0").performClick().assertIsFocused()
        rule.waitForIdle()
        rule.runOnIdle { assertThat(grid.firstVisibleItemIndex).isGreaterThan(0) }
    }

    private fun position(): Position {
        val bounds = rule.onNodeWithTag("live_area_selector").fetchSemanticsNode().boundsInRoot
        return rule.runOnIdle { Position(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset, bounds) }
    }

    private fun assertStableFrames(expected: Position) {
        repeat(8) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
            assertThat(position()).isEqualTo(expected)
        }
    }

    private data class Position(
        val index: Int,
        val offset: Int,
        val bounds: Rect,
    )

    private companion object {
        fun initialState() =
            LiveHomeUiState(
                followItems = (1..4).map { room(it.toLong()) },
                areaList =
                    listOf(
                        LiveAreaParent(10, "游戏", listOf(LiveAreaChild("9", "策略", hotStatus = 0))),
                        LiveAreaParent(20, "知识", listOf(LiveAreaChild("18", "科学", hotStatus = 0))),
                    ),
                recommendedAreas = listOf(LiveAreaEntrance(1, "策略", 9, 10), LiveAreaEntrance(2, "科学", 18, 20)),
                selectedAreaId = 9,
                recommendItems = (100..139).map { room(it.toLong()) },
                recommendHasMore = false,
            )

        fun room(id: Long) =
            LiveRoomCardData(
                roomId = id,
                title = "直播$id",
                uname = "主播$id",
                uid = id,
                cover = "",
                face = "",
                areaV2Name = "真实子分区fixture",
                areaV2ParentName = "真实父分区fixture",
                onlineString = "100",
                watchedString = "",
            )
    }
}
