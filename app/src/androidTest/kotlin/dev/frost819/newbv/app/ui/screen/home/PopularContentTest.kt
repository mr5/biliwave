package dev.frost819.newbv.app.ui.screen.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.google.common.truth.Truth.assertThat
import dev.frost819.newbv.app.ui.component.rememberFocusSaver
import dev.frost819.newbv.app.ui.component.videocard.VideoCardData
import dev.frost819.newbv.biliapi.entity.rank.PopularSource
import dev.frost819.newbv.core.theme.BVTheme
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 用本地视频 fixture 验证真实热门分类目录和三列遥控边界，不模拟网络成功或像素验收。 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class PopularContentTest {
    @get:Rule val rule = createComposeRule()
    private val selections = mutableListOf<String>()
    private val plays = mutableListOf<Long>()
    private var loads = 0
    private val sourceLoading = mutableStateOf(false)

    private fun setContent(
        empty: Boolean = false,
        error: Boolean = false,
    ) {
        rule.setContent {
            var source by remember { mutableStateOf<PopularSource>(PopularSource.General) }
            val contentRequester = remember { FocusRequester() }
            val topRequester = remember { FocusRequester() }
            val window = LocalWindowInfo.current
            var topLaidOut by remember { mutableStateOf(false) }
            val cards =
                remember(source, sourceLoading.value) {
                    if (empty || sourceLoading.value) {
                        emptyList()
                    } else {
                        (0 until 60).map { index ->
                            VideoCardData(
                                avid = (if (source == PopularSource.General) 1_000L else 2_000L) + index,
                                title = "${source.label}视频 $index",
                                cover = "",
                                upName = "测试创作者",
                            )
                        }
                    }
                }
            BVTheme(density = 2f, reduceMotion = true) {
                Column(Modifier.fillMaxSize()) {
                    Button(
                        modifier =
                            Modifier
                                .height(62.dp)
                                .focusRequester(topRequester)
                                .onGloballyPositioned { topLaidOut = true }
                                .onPreviewKeyEvent {
                                    it.key == Key.DirectionDown &&
                                        it.type == KeyEventType.KeyDown &&
                                        contentRequester.requestFocus()
                                },
                        onClick = {},
                    ) { Text("热门顶部导航") }
                    PopularContent(
                        modifier = Modifier.weight(1f).focusRequester(contentRequester),
                        source = source,
                        items = cards,
                        isLoading = sourceLoading.value,
                        isError = error,
                        hasMore = empty,
                        focusSaver = rememberFocusSaver(),
                        onSelectSource = {
                            selections += it.id
                            sourceLoading.value = true
                            source = it
                        },
                        onLoadMore = { loads++ },
                        onRefresh = { loads++ },
                        onPlay = { plays += it.avid },
                        onDetail = {},
                        onUp = {},
                        onWatchLater = {},
                        onFocusNavigation = { topRequester.requestFocus() },
                    )
                }
            }
            LaunchedEffect(Unit) {
                snapshotFlow { window.isWindowFocused && topLaidOut }.first { it }
                var accepted = false
                while (!accepted) {
                    withFrameNanos { }
                    accepted = topRequester.requestFocus()
                }
            }
        }
        focusText("热门顶部导航")
    }

    private fun focusText(label: String) {
        rule.waitUntil(5_000) {
            runCatching { rule.onNode(hasText(label) and isFocused()).isDisplayed() }.getOrDefault(false)
        }
        rule.onNode(hasText(label) and isFocused()).assertIsFocused().assertIsDisplayed()
    }

    private fun focusCard(aid: Long) {
        rule.waitUntil(5_000) {
            runCatching { rule.onNode(hasTestTag("video_cover_$aid") and isFocused()).isDisplayed() }
                .getOrDefault(false)
        }
        rule.onNodeWithTag("video_cover_$aid").assertIsFocused().assertIsDisplayed()
    }

    private fun press(
        key: Key,
        count: Int = 1,
    ) {
        rule.onNode(isFocused()).performKeyInput { repeat(count) { pressKey(key) } }
        rule.waitForIdle()
    }

    @Test
    fun focusSelectsWeeklyBeforeConfirmRightEntersThreeColumnsAndLeftPreservesInternalMovement() {
        setContent()
        press(Key.DirectionDown)
        focusText("综合热门")
        press(Key.DirectionRight)
        focusCard(1_000)
        val first = rule.onNodeWithTag("video_cover_1000").fetchSemanticsNode().boundsInRoot
        val second = rule.onNodeWithTag("video_cover_1001").fetchSemanticsNode().boundsInRoot
        val third = rule.onNodeWithTag("video_cover_1002").fetchSemanticsNode().boundsInRoot
        val grid = rule.onNodeWithTag("popular_grid_general").fetchSemanticsNode().boundsInRoot
        assertThat(first.width).isWithin(1f).of((grid.width - (20 + 40 + 33 * 2) * 2f) / 3f)
        assertThat(second.top).isWithin(1f).of(first.top)
        assertThat(third.top).isWithin(1f).of(first.top)
        press(Key.DirectionRight)
        focusCard(1_001)
        press(Key.DirectionLeft)
        focusCard(1_000)
        press(Key.DirectionLeft)
        focusText("综合热门")
        press(Key.DirectionDown)
        focusText("每周必看")
        rule.onNodeWithText("每周必看").assertIsSelected()
        rule.onNodeWithTag("popular_grid_weekly").assertIsDisplayed()
        rule.runOnIdle { assertThat(selections).containsExactly("weekly") }
        press(Key.DirectionCenter)
        rule.runOnIdle {
            assertThat(selections).containsExactly("weekly")
            sourceLoading.value = false
        }
        rule.waitForIdle()
        press(Key.DirectionRight)
        focusCard(2_000)
        press(Key.DirectionCenter)
        rule.runOnIdle { assertThat(plays).containsExactly(2_000L) }
        press(Key.DirectionLeft)
        focusText("每周必看")
        rule.runOnIdle { assertThat(selections).containsExactly("weekly") }
    }

    @Test
    fun allEighteenRealSourcesAreReachableAndExtraDownStopsAtAnimals() {
        setContent()
        press(Key.DirectionDown)
        focusText("综合热门")
        PopularSource.all.drop(1).forEach { source ->
            press(Key.DirectionDown)
            focusText(source.label)
            rule.onNodeWithText(source.label).assertIsSelected()
        }
        assertThat(PopularSource.all).hasSize(18)
        focusText("动物")
        press(Key.DirectionDown, 2)
        focusText("动物")
        rule.runOnIdle {
            assertThat(selections).containsExactlyElementsIn(PopularSource.all.drop(1).map { it.id }).inOrder()
            assertThat(loads).isEqualTo(0)
        }
    }

    @Test
    fun errorKeepsRealRetryReachableAndFirstCategoryUpReturnsToTopNavigation() {
        setContent(empty = true, error = true)
        press(Key.DirectionDown)
        focusText("综合热门")
        press(Key.DirectionRight)
        focusText("重试")
        press(Key.DirectionCenter)
        rule.runOnIdle { assertThat(loads).isEqualTo(1) }
        rule.onNodeWithText("重试").performTouchInput { click() }
        rule.waitForIdle()
        rule.runOnIdle { assertThat(loads).isEqualTo(2) }
        rule.onNodeWithText("重试").performClick()
        rule.waitForIdle()
        rule.runOnIdle { assertThat(loads).isEqualTo(3) }
        press(Key.DirectionLeft)
        focusText("综合热门")
        press(Key.DirectionUp)
        focusText("热门顶部导航")
    }

    @Test
    fun filteredEmptyPageWithRemainingCursorOffersContinueLoadingInsteadOfClaimingNoMore() {
        setContent(empty = true)
        press(Key.DirectionDown)
        focusText("综合热门")
        press(Key.DirectionRight)
        focusText("继续加载")
        press(Key.DirectionCenter)
        rule.runOnIdle { assertThat(loads).isEqualTo(1) }
    }

    @Test
    fun changingSourceLoadsItsOwnFirstPageInsteadOfReusingThePreviousGridPosition() {
        setContent()
        press(Key.DirectionDown)
        focusText("综合热门")
        press(Key.DirectionRight)
        focusCard(1_000)
        press(Key.DirectionDown, 6)
        focusCard(1_018)
        press(Key.DirectionLeft)
        focusText("综合热门")
        press(Key.DirectionDown)
        focusText("每周必看")
        // 与真实 VM 一致，切源先清空列表并展示 pending，再完成新源第一页。
        rule.runOnIdle { assertThat(sourceLoading.value).isTrue() }
        rule.onNodeWithTag("video_cover_1018").assertDoesNotExist()
        rule.runOnIdle { sourceLoading.value = false }
        rule.waitForIdle()
        press(Key.DirectionRight)
        focusCard(2_000)
        press(Key.DirectionDown, 2)
        focusCard(2_006)
        press(Key.DirectionLeft)
        focusText("每周必看")
        press(Key.DirectionUp)
        focusText("综合热门")
        rule.runOnIdle { assertThat(sourceLoading.value).isTrue() }
        rule.onNodeWithTag("video_cover_2006").assertDoesNotExist()
        rule.runOnIdle { sourceLoading.value = false }
        rule.waitForIdle()
        press(Key.DirectionRight)
        focusCard(1_000)
        rule.runOnIdle { assertThat(selections).containsExactly("weekly", "general").inOrder() }
    }
}
